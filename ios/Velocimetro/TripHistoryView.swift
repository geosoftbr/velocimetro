import LocalAuthentication
import MapKit
import SwiftUI

/// Histórico de viagens. Só abre depois do Face ID (ou código do iPhone) e volta a trancar
/// quando o app sai da tela.
struct TripHistoryView: View {
    @ObservedObject var t: SpeedTracker
    @Environment(\.scenePhase) private var scenePhase
    @State private var unlocked = false
    @State private var authError: String?
    @State private var trips: [TripRecord] = []
    @State private var loadError: String?

    var body: some View {
        Group {
            if unlocked { list } else { lockScreen }
        }
        .navigationTitle("Histórico de viagens")
        .navigationBarTitleDisplayMode(.inline)
        .task { if !unlocked { await authenticate() } }
        .onChange(of: scenePhase) { if scenePhase != .active { unlocked = false; trips = [] } }
    }

    // MARK: Trava

    private var lockScreen: some View {
        VStack(spacing: 16) {
            Image(systemName: "lock.fill").font(.system(size: 44)).foregroundStyle(Color.velDim)
            Text("Histórico protegido").font(.headline)
            if let authError { Text(authError).font(.footnote).foregroundStyle(Color.velDim).multilineTextAlignment(.center) }
            Button("Desbloquear") { Task { await authenticate() } }
                .buttonStyle(.borderedProminent).tint(Color.velAcc).foregroundStyle(Color(hex: 0x002200))
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func authenticate() async {
        #if DEBUG
        // Simulador sem código configurado: `-skipAuth` abre direto (só em builds de teste).
        if ProcessInfo.processInfo.arguments.contains("-skipAuth") { unlocked = true; reload(); return }
        #endif
        let ctx = LAContext()
        ctx.localizedCancelTitle = "Cancelar"
        var err: NSError?
        // .deviceOwnerAuthentication: Face ID e, se falhar, o código do iPhone
        guard ctx.canEvaluatePolicy(.deviceOwnerAuthentication, error: &err) else {
            authError = "Configure um código no iPhone para proteger o histórico."
            return
        }
        do {
            try await ctx.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Ver o histórico de viagens")
            unlocked = true
            authError = nil
            reload()
        } catch {
            authError = "Não foi possível confirmar que é você."
        }
    }

    private func reload() {
        do { trips = try TripStore.all(); loadError = nil }
        catch { loadError = error.localizedDescription }
    }

    // MARK: Lista

    private var list: some View {
        List {
            if let e = loadError ?? t.recordError {
                Section { Label(e, systemImage: "exclamationmark.triangle").foregroundStyle(Color.velBad) }
            }
            if trips.isEmpty {
                Section {
                    Text("Nenhuma viagem gravada ainda. Toque em Iniciar viagem e, ao terminar, em Parar viagem.")
                        .foregroundStyle(Color.velDim)
                }
            }
            ForEach(trips) { trip in
                NavigationLink { TripDetailView(trip: trip, unit: t.unit) } label: { TripRow(trip: trip, unit: t.unit) }
            }
            .onDelete { idx in
                for i in idx { try? TripStore.delete(trips[i].id) }
                trips.remove(atOffsets: idx)
            }
            Section {} footer: {
                Text("Guardado no Keychain do iCloud: criptografado de ponta a ponta e acessível só por este app. Sincroniza com os seus outros aparelhos quando Ajustes › [seu nome] › iCloud › Senhas e Chaves estiver ligado.")
            }
        }
        .refreshable { reload() }
    }
}

private struct TripRow: View {
    let trip: TripRecord
    let unit: SpeedUnit

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(trip.startedAt.formatted(.dateTime.day().month(.abbreviated).hour().minute()))
                    .font(.headline)
                if trip.inProgress {
                    Text("em andamento").font(.caption.weight(.semibold)).foregroundStyle(Color.velAcc)
                } else if trip.interrupted {
                    Text("interrompida").font(.caption.weight(.semibold)).foregroundStyle(Color.velWarn)
                }
                Spacer()
                Text(trip.duration.map(TripFormat.duration) ?? "—").font(.headline).monospacedDigit()
            }
            Text(TripFormat.route(trip)).font(.subheadline).foregroundStyle(Color.velDim).lineLimit(2)
            Text(TripFormat.distance(trip.distance, unit)).font(.caption).foregroundStyle(Color.velDim)
        }
        .padding(.vertical, 2)
    }
}

struct TripDetailView: View {
    let trip: TripRecord
    let unit: SpeedUnit

    var body: some View {
        List {
            if trip.start != nil || trip.end != nil {
                Section {
                    Map(initialPosition: .automatic) {
                        if let s = trip.start { Marker("Início", systemImage: "flag", coordinate: s.coordinate).tint(.green) }
                        if let e = trip.end { Marker("Fim", systemImage: "flag.checkered", coordinate: e.coordinate).tint(.red) }
                    }
                    .frame(height: 220)
                    .listRowInsets(EdgeInsets())
                }
            }
            Section("Tempo") {
                LabeledContent("Início", value: trip.startedAt.formatted(date: .abbreviated, time: .shortened))
                LabeledContent("Fim", value: TripFormat.end(trip))
                LabeledContent("Tempo decorrido", value: trip.duration.map(TripFormat.duration) ?? "—")
            }
            Section("Trajeto") {
                place("Saída", trip.start)
                place("Chegada", trip.end)
                LabeledContent("Distância", value: TripFormat.distance(trip.distance, unit))
                LabeledContent("Velocidade máxima", value: "\(Int((trip.maxSpeed * unit.factor).rounded())) \(unit.label)")
                if let duration = trip.duration, duration > 0, trip.distance > 0 {
                    LabeledContent("Média", value: "\(Int((trip.distance / duration * unit.factor).rounded())) \(unit.label)")
                }
            }
        }
        .monospacedDigit()
        .navigationTitle(trip.startedAt.formatted(date: .abbreviated, time: .omitted))
        .navigationBarTitleDisplayMode(.inline)
    }

    @ViewBuilder private func place(_ label: String, _ p: TripRecord.Place?) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(.caption).foregroundStyle(Color.velDim)
            if let p {
                Text(p.address.isEmpty ? "Endereço não encontrado" : p.address)
                Text(String(format: "%.5f, %.5f  ±%.0f m", p.lat, p.lon, p.accuracy))
                    .font(.caption).foregroundStyle(Color.velDim)
            } else {
                Text("Sem sinal de GPS").foregroundStyle(Color.velDim)
            }
        }
    }
}

enum TripFormat {
    static func end(_ t: TripRecord) -> String {
        if let e = t.endedAt { return e.formatted(date: .abbreviated, time: .shortened) }
        if t.inProgress { return "em andamento" }
        guard let u = t.updatedAt else { return "interrompida" }
        return "interrompida, \(u.formatted(date: .abbreviated, time: .shortened))"
    }

    static func duration(_ s: TimeInterval) -> String {
        let t = max(0, Int(s))
        let h = t / 3600, m = (t % 3600) / 60, sec = t % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%d:%02d", m, sec)
    }

    static func distance(_ m: Double, _ unit: SpeedUnit) -> String {
        String(format: "%.1f %@", m / unit.distMeters, unit.distLabel).replacingOccurrences(of: ".", with: ",")
    }

    static func route(_ t: TripRecord) -> String {
        let a = t.start.map { $0.address.isEmpty ? "local sem endereço" : $0.address } ?? "sem GPS"
        let b = t.endedAt == nil ? "…" : (t.end.map { $0.address.isEmpty ? "local sem endereço" : $0.address } ?? "sem GPS")
        return "\(a) → \(b)"
    }
}
