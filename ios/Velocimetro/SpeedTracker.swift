import ActivityKit
import CoreLocation
import SwiftUI
import UIKit

enum SpeedUnit: String, CaseIterable {
    case kmh, mph
    var factor: Double { self == .kmh ? 3.6 : 2.236936 }
    var label: String { self == .kmh ? "km/h" : "mph" }
    var distLabel: String { self == .kmh ? "km" : "mi" }
    var distMeters: Double { self == .kmh ? 1000 : 1609.344 }
    var scaleMax: Double { self == .kmh ? 200 : 120 }
}

struct Trip: Codable {
    var max: Double = 0      // m/s
    var dist: Double = 0     // m
    var moving: Double = 0   // s
}

enum GPSQuality { case none, weak, ok }

@MainActor
final class SpeedTracker: NSObject, ObservableObject {
    // Estado mostrado na tela
    @Published private(set) var speed: Double = 0          // m/s, suavizada
    @Published private(set) var accuracy: Double = -1
    @Published private(set) var quality: GPSQuality = .none
    @Published private(set) var status = "Aguardando GPS"
    @Published private(set) var road = RoadInfo()
    @Published private(set) var roadSearched = false
    @Published private(set) var trip: Trip
    @Published private(set) var running = false
    @Published private(set) var authDenied = false
    /// Por que o widget (Live Activity) não pôde ser criado; nil se está tudo certo.
    @Published private(set) var activityError: String?
    /// Última leitura do GPS, para o painel para nerds.
    @Published private(set) var fix: CLLocation?

    // Ajustes
    @Published var unit: SpeedUnit { didSet { defaults.set(unit.rawValue, forKey: "unit"); pushActivity(force: true) } }
    /// 0 = desligado, -1 = automático (OSM), >0 = limite fixo na unidade atual
    @Published var limitMode: Int { didSet { defaults.set(limitMode, forKey: "limitMode"); pushActivity(force: true) } }

    private let manager = CLLocationManager()
    private let lookup = RoadLookup()
    private let defaults = UserDefaults.standard
    private var last: CLLocation?
    private var lastFix = Date.distantPast
    private var watchdog: Timer?
    private var bgSession: CLBackgroundActivitySession?
    private var activity: Activity<SpeedActivityAttributes>?
    private var lastPushed: SpeedActivityAttributes.ContentState?
    private var lastPushTime = Date.distantPast
    private var wantsStart = false
    // Registro da viagem atual (histórico no Keychain do iCloud)
    @Published private(set) var record: TripRecord?
    @Published private(set) var recordError: String?
    private var recordDistBase: Double = 0

    override init() {
        unit = SpeedUnit(rawValue: UserDefaults.standard.string(forKey: "unit") ?? "") ?? .kmh
        limitMode = UserDefaults.standard.object(forKey: "limitMode") as? Int ?? -1
        if let d = UserDefaults.standard.data(forKey: "trip"), let t = try? JSONDecoder().decode(Trip.self, from: d) {
            trip = t
        } else {
            trip = Trip()
        }
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBestForNavigation
        manager.activityType = .automotiveNavigation
        manager.distanceFilter = kCLDistanceFilterNone
        manager.pausesLocationUpdatesAutomatically = false
    }

    // MARK: - Valores na unidade atual

    var displaySpeed: Int { Int((speed * unit.factor).rounded()) }
    var displayMax: Int { Int((trip.max * unit.factor).rounded()) }
    var displayAvg: Int { trip.moving > 0 ? Int((trip.dist / trip.moving * unit.factor).rounded()) : 0 }
    var displayDist: String { String(format: "%.1f", trip.dist / unit.distMeters).replacingOccurrences(of: ".", with: ",") }
    var displayTime: String { let m = Int(trip.moving / 60); return "\(m / 60):" + String(format: "%02d", m % 60) }

    /// Limite atual na unidade escolhida, ou nil.
    var limit: Int? {
        switch limitMode {
        case -1:
            guard let k = road.limitKmh else { return nil }
            return unit == .kmh ? k : Int((Double(k) / 1.609344).rounded())
        case 0: return nil
        default: return limitMode
        }
    }
    var limitEstimated: Bool { limitMode == -1 && road.estimated && limit != nil }
    var isOver: Bool { if let limit { return displaySpeed > limit } else { return false } }

    // MARK: - Início e fim da viagem

    func start() {
        switch manager.authorizationStatus {
        case .notDetermined:
            wantsStart = true
            manager.requestWhenInUseAuthorization()
            return // continua em locationManagerDidChangeAuthorization
        case .denied, .restricted:
            authDenied = true
            status = "Localização negada"
            return
        default: break
        }
        authDenied = false
        manager.allowsBackgroundLocationUpdates = true
        manager.showsBackgroundLocationIndicator = true
        bgSession = CLBackgroundActivitySession()
        manager.startUpdatingLocation()
        running = true
        UIApplication.shared.isIdleTimerDisabled = true
        beginRecord()
        startActivity()
        watchdog?.invalidate()
        watchdog = Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.checkSignal() }
        }
    }

    func stop() {
        finishRecord()
        manager.stopUpdatingLocation()
        manager.allowsBackgroundLocationUpdates = false
        bgSession?.invalidate()
        bgSession = nil
        watchdog?.invalidate()
        running = false
        speed = 0
        last = nil
        status = "Viagem parada"
        quality = .none
        UIApplication.shared.isIdleTimerDisabled = false
        endActivity()
    }

    func dismissAuthAlert() { authDenied = false }

    func resetTrip() {
        trip = Trip()
        // os totais zeram, mas a viagem em andamento mantém a distância que já tinha
        recordDistBase = -(record?.distance ?? 0)
        saveTrip()
    }

    private func checkSignal() {
        // marca a viagem como viva mesmo sem GPS (túnel, garagem), para não parecer interrompida
        if running, Date().timeIntervalSince(lastRecordSave) >= 30 { persistRecord() }
        if running, lastFix != .distantPast, Date().timeIntervalSince(lastFix) > 6 {
            quality = .none
            status = "Sinal perdido"
            speed = 0
            pushActivity()
        }
    }

    private func saveTrip() {
        if let d = try? JSONEncoder().encode(trip) { defaults.set(d, forKey: "trip") }
    }

    // MARK: - Cada leitura do GPS (mesma lógica da versão web)

    private func handle(_ loc: CLLocation) {
        lastFix = Date()
        fix = loc
        let a = loc.horizontalAccuracy
        accuracy = a
        quality = a <= 15 ? .ok : (a <= 40 ? .weak : .none)
        status = "GPS ±\(Int(a.rounded())) m"

        var s: Double? = loc.speed >= 0 ? loc.speed : nil
        if let last {
            let dt = loc.timestamp.timeIntervalSince(last.timestamp)
            let d = loc.distance(from: last)
            if s == nil, dt > 0 { s = d / dt }
            if dt > 0, dt < 10, a <= 50, (s ?? 0) > 0.8 {
                trip.dist += d
                trip.moving += dt
            }
        }
        var v = s ?? 0
        if v < 0.6 { v = 0 }
        var sm = speed * 0.35 + v * 0.65
        if sm < 0.5 { sm = 0 }
        speed = sm
        if sm > trip.max, a <= 30 { trip.max = sm }
        last = loc
        saveTrip()
        updateRecord(loc, speed: sm)

        if lookup.shouldLookup(loc) {
            Task {
                if let info = await lookup.lookup(loc) { road = info }
                roadSearched = true
                pushActivity(force: true)
            }
        }
        pushActivity()
    }

    // MARK: - Histórico de viagens

    private func beginRecord() {
        recordDistBase = trip.dist
        record = TripRecord()
        persistRecord()
    }

    /// Grava o local de início na primeira leitura boa e mantém distância e máxima da viagem.
    private func updateRecord(_ loc: CLLocation, speed: Double) {
        guard var r = record else { return }
        r.distance = max(0, trip.dist - recordDistBase)
        if speed > r.maxSpeed, loc.horizontalAccuracy <= 30 { r.maxSpeed = speed }
        if r.start == nil, loc.horizontalAccuracy >= 0, loc.horizontalAccuracy <= 50 {
            r.start = .init(loc)
            record = r
            persistRecord()
            let id = r.id
            Task {
                guard let addr = await RoadLookup.address(for: loc) else { return }
                self.setAddress(addr, start: true, id: id)
            }
            return
        }
        record = r
        // grava de tempos em tempos, para não perder a viagem se o app for fechado
        if Date().timeIntervalSince(lastRecordSave) >= 30 { persistRecord() }
    }

    private func finishRecord() {
        guard var r = record else { return }
        r.endedAt = Date()
        r.distance = max(0, trip.dist - recordDistBase)
        if let loc = last, loc.horizontalAccuracy >= 0, loc.horizontalAccuracy <= 100 {
            r.end = .init(loc)
            let id = r.id
            Task {
                guard let addr = await RoadLookup.address(for: loc) else { return }
                self.setAddress(addr, start: false, id: id)
            }
        }
        record = r
        persistRecord()
        record = nil
        lastFinished = r
    }

    /// Endereço chega depois (consulta na internet): atualiza o registro já gravado.
    private func setAddress(_ addr: String, start: Bool, id: UUID) {
        var r: TripRecord
        if let cur = record, cur.id == id { r = cur }
        else if let fin = lastFinished, fin.id == id { r = fin }
        else { return }
        if start { r.start?.address = addr } else { r.end?.address = addr }
        if record?.id == id { record = r } else { lastFinished = r }
        save(r)
    }

    private var lastFinished: TripRecord?
    private var lastRecordSave = Date.distantPast
    /// Sensores, para enviar o resumo da telemetria à Live Activity (CarPlay e Apple Watch).
    weak var telemetry: Telemetry?

    private func persistRecord() {
        guard var r = record else { return }
        if r.endedAt == nil { r.updatedAt = Date(); record = r }
        save(r)
    }

    private func save(_ r: TripRecord) {
        lastRecordSave = Date()
        do { try TripStore.save(r); recordError = nil }
        catch { recordError = error.localizedDescription }
    }

    // MARK: - Live Activity (tela bloqueada, Dynamic Island e CarPlay)

    private var activityState: SpeedActivityAttributes.ContentState {
        var s = SpeedActivityAttributes.ContentState(
            speed: displaySpeed, limit: limit, limitEstimated: limitEstimated,
            road: road.name.isEmpty ? "Velocímetro" : road.name, unit: unit.label)
        s.info = WidgetInfo.selected(defaults).compactMap(infoSlot)
        return s
    }

    /// Só o necessário para a informação escolhida, para não gerar atualizações à toa.
    private func infoSlot(_ kind: WidgetInfo) -> InfoSlot? {
        switch kind {
        case .none:
            return nil
        case .time:
            guard let r = record else { return nil }
            return InfoSlot(kind: kind, since: r.startedAt)
        case .distance:
            guard let r = record else { return nil }
            return InfoSlot(kind: kind, text: TripFormat.distance(r.distance, unit))
        case .gForce:
            guard let tel = telemetry, tel.hasDeviceMotion else { return nil }
            // arredonda para não gerar atualizações por ruído
            let g = (tel.gHorizontal * 10).rounded() / 10
            return InfoSlot(kind: kind, text: String(format: "%.1f g", g).replacingOccurrences(of: ".", with: ","),
                            level: g >= 0.4 ? 1 : 0)
        case .altitude:
            let alt = telemetry?.absoluteAltitude
                ?? fix.flatMap { $0.verticalAccuracy >= 0 ? $0.altitude : nil }
            guard let alt else { return nil }
            return InfoSlot(kind: kind, text: "\(Int((alt / 5).rounded() * 5)) m")
        case .thermal:
            let th = telemetry?.thermal ?? ProcessInfo.processInfo.thermalState
            let level = th == .nominal ? 0 : (th == .fair ? 1 : 2)
            return InfoSlot(kind: kind, text: telemetry?.thermalText ?? "—", level: level)
        }
    }

    private func startActivity() {
        guard ActivityAuthorizationInfo().areActivitiesEnabled else {
            activityError = "Widget desligado: ative Atividades ao Vivo nos Ajustes do iPhone"
            return
        }
        // Fecha atividades antigas que tenham sobrado de outra execução
        for old in Activity<SpeedActivityAttributes>.activities where old.id != activity?.id {
            Task { await old.end(nil, dismissalPolicy: .immediate) }
        }
        guard activity == nil else { return }
        let state = activityState
        do {
            activity = try Activity.request(
                attributes: SpeedActivityAttributes(),
                content: .init(state: state, staleDate: Date().addingTimeInterval(30)),
                pushType: nil)
            activityError = nil
        } catch {
            // Ex.: o iOS só permite criar com o app na frente. ensureActivity() tenta de novo.
            activityError = "Widget não iniciou: \(error.localizedDescription)"
            return
        }
        lastPushed = state
        lastPushTime = Date()
    }

    /// Recria o widget se ele não foi criado ou foi encerrado (pelo sistema ou dispensado) durante
    /// a viagem. Chamar com o app na frente: o iOS não permite criar em segundo plano.
    func ensureActivity() {
        guard running else { return }
        if let a = activity, a.activityState == .ended || a.activityState == .dismissed { activity = nil }
        if activity == nil { startActivity() }
    }

    /// Atualiza no máximo a cada 1 s e só quando algo mudou, para não ser limitado pelo sistema.
    private func pushActivity(force: Bool = false) {
        guard let activity else { return }
        let state = activityState
        guard state != lastPushed else { return }
        guard force || Date().timeIntervalSince(lastPushTime) >= 1 else { return }
        lastPushed = state
        lastPushTime = Date()
        Task { await activity.update(.init(state: state, staleDate: Date().addingTimeInterval(30))) }
    }

    private func endActivity() {
        activityError = nil
        guard let activity else { return }
        self.activity = nil
        lastPushed = nil
        Task { await activity.end(nil, dismissalPolicy: .immediate) }
    }
}

extension SpeedTracker: CLLocationManagerDelegate {
    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let loc = locations.last else { return }
        Task { @MainActor in self.handle(loc) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        let denied = (error as? CLError)?.code == .denied
        Task { @MainActor in
            self.quality = .none
            self.status = denied ? "Localização negada" : "Sem sinal de GPS"
            if denied { self.authDenied = true; self.stop() }
        }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let st = manager.authorizationStatus
        Task { @MainActor in
            switch st {
            case .authorizedWhenInUse, .authorizedAlways:
                if self.wantsStart, !self.running { self.wantsStart = false; self.start() }
            case .denied, .restricted:
                self.authDenied = true
                self.status = "Localização negada"
            default: break
            }
        }
    }
}
