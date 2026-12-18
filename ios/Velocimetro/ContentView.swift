import SwiftUI

struct ContentView: View {
    @StateObject private var t = SpeedTracker()
    @State private var showSettings = false
    @State private var blink = false
    @State private var showNerd = false
    /// Início da contagem para iniciar/parar a viagem (nil = nenhuma ação pendente).
    @State private var pendingSince: Date?
    @State private var pendingTask: Task<Void, Never>?
    private let confirmDelay: TimeInterval = 3
    @AppStorage("telemetry") private var telemetry = false
    @AppStorage("widgetInfo1") private var widgetInfo1 = WidgetInfo.defaults[0]
    @AppStorage("widgetInfo2") private var widgetInfo2 = WidgetInfo.defaults[1]
    /// @State, e não @StateObject, de propósito: os sensores publicam 30 vezes por segundo, e observar
    /// aqui redesenharia a tela toda e os Ajustes, que perderiam toques. Quem mostra os valores observa.
    @State private var tel = Telemetry()
    @Environment(\.verticalSizeClass) private var vClass
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 0) {
                topBar
                street
                if vClass == .compact {
                    HStack(spacing: 24) {
                        gauge
                        VStack(spacing: 16) {
                            if telemetry { telemetryStrip }
                            limitBar
                        }
                        .frame(maxWidth: 300)
                    }
                    .frame(maxHeight: .infinity)
                } else {
                    VStack(spacing: 12) {
                        if telemetry { telemetryStrip.frame(maxWidth: 560) }
                        Spacer(minLength: 0)
                        gauge
                        limitBar
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, telemetry ? 8 : 0)
                    .frame(maxHeight: .infinity)
                }
                stats
                if let err = t.activityError {
                    Text(err).font(.footnote).foregroundStyle(Color.velWarn)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 16).padding(.top, 8)
                }
                startButton
            }
        }
        .preferredColorScheme(.dark)
        .sheet(isPresented: $showSettings) { SettingsView(t: t).equatable().presentationDetents([.medium, .large]) }
        .sheet(isPresented: $showNerd) { NerdPanelView(t: t, tel: tel) }
        .onAppear { t.telemetry = tel; syncTelemetry() }
        .onChange(of: telemetry) { syncTelemetry() }
        .onChange(of: scenePhase) {
            syncTelemetry()
            if scenePhase == .active {
                t.ensureActivity()
            } else if pendingSince != nil, !t.running {
                // Saiu do app ou bloqueou a tela durante a contagem: inicia já, porque em segundo
                // plano o iOS suspende a contagem e não deixa criar o widget.
                cancelPending()
                t.start()
            }
        }
        .onChange(of: t.running) { syncTelemetry(); cancelPending() }
        .onChange(of: widgetInfo1) { syncTelemetry() }
        .onChange(of: widgetInfo2) { syncTelemetry() }
        .task {
            #if DEBUG
            // Para testes no simulador: `-autostart` inicia a viagem sem tocar na tela.
            if ProcessInfo.processInfo.arguments.contains("-autostart") { t.start() }
            #endif
            // pisca o número quando passa do limite
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(500))
                blink = t.isOver ? !blink : false
            }
        }
    }

    /// Sensores ligados com a telemetria ativada e o app na frente, ou durante a viagem quando
    /// uma das informações escolhidas para o CarPlay e o relógio depende deles.
    private func syncTelemetry() {
        let widgetNeeds = widgetInfo1.needsSensors || widgetInfo2.needsSensors
        let on = (telemetry && scenePhase == .active) || (t.running && (telemetry || widgetNeeds))
        if on { tel.start() } else { tel.stop() }
    }

    // MARK: Partes da tela

    private var telemetryStrip: some View {
        TelemetryStrip(tel: tel, fix: t.fix)
            .onTapGesture { showNerd = true }
            .accessibilityAddTraits(.isButton)
            .accessibilityHint("Abre o painel para nerds")
    }

    private var topBar: some View {
        HStack {
            Circle().fill(dotColor).frame(width: 10, height: 10)
            Text(t.status).font(.subheadline).foregroundStyle(Color.velDim).lineLimit(1)
            Spacer()
            ExpiryBadge()
            if telemetry {
                Button { showNerd = true } label: {
                    Image(systemName: "waveform.path.ecg")
                        .font(.subheadline.weight(.semibold))
                        .frame(width: 44, height: 44)
                        .background(Color(hex: 0x111619), in: RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.velLine))
                }
                .foregroundStyle(Color.velAcc)
                .accessibilityLabel("Painel para nerds")
            }
            Button { showSettings = true } label: {
                Text("Ajustes").font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 12).frame(minHeight: 44)
                    .background(Color(hex: 0x111619), in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.velLine))
            }
            .foregroundStyle(.white)
        }
        .padding(.horizontal, 16).padding(.vertical, 6)
    }

    private var dotColor: Color {
        switch t.quality { case .ok: .velAcc; case .weak: .velWarn; case .none: .velBad }
    }

    private var street: some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 2) {
                Text(roadTitle)
                    .font(.system(size: 26, weight: .bold))
                    .lineLimit(1).truncationMode(.tail)
                Text(t.road.area).font(.subheadline).foregroundStyle(Color.velDim).lineLimit(1)
            }
            Spacer(minLength: 12)
            LimitSign(limit: t.limit, estimated: t.limitEstimated)
                .scaleEffect(t.isOver && blink ? 1.1 : 1)
                .animation(.easeInOut(duration: 0.4), value: blink)
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 72)
    }

    private var roadTitle: String {
        if !t.road.name.isEmpty { return t.road.name }
        if !t.running { return "Toque em Iniciar" }
        return t.roadSearched ? "Rua não identificada" : "Procurando a rua…"
    }

    private var gauge: some View {
        GaugeView(value: Double(t.displaySpeed), maxValue: t.unit.scaleMax, limit: t.limit,
                  number: t.displaySpeed, unitLabel: t.unit.label, over: t.isOver)
            .opacity(t.isOver && blink ? 0.6 : 1)
            .animation(.easeOut(duration: 0.4), value: t.displaySpeed)
            .frame(maxWidth: 560)
    }

    private var limitBar: some View {
        let v = t.displaySpeed
        let ref = Double(t.limit ?? Int(t.unit.scaleMax))
        let frac = min(1, Double(v) / max(1, ref))
        let color: Color = {
            guard let lim = t.limit else { return .velAcc }
            return v > lim ? .velBad : (frac >= 0.9 ? .velWarn : .velAcc)
        }()
        return VStack(spacing: 6) {
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Capsule().fill(Color(hex: 0x12181C))
                        .overlay(Capsule().stroke(Color(hex: 0x1F282D)))
                    Capsule().fill(color)
                        .frame(width: g.size.width * frac)
                        .shadow(color: color.opacity(0.7), radius: 6)
                }
            }
            .frame(height: 14)
            .animation(.easeOut(duration: 0.4), value: frac)
            HStack {
                if let lim = t.limit {
                    Text(v > lim ? "\(v - lim) acima do limite" : "faltam \(lim - v)")
                    Spacer()
                    Text("limite\(t.limitEstimated ? " estimado" : "") ") + Text("\(lim)").bold().foregroundColor(.white)
                } else {
                    Text("sem limite definido"); Spacer()
                }
            }
            .font(.footnote).foregroundStyle(Color.velDim)
        }
        .frame(maxWidth: 520)
    }

    private var stats: some View {
        HStack(spacing: 0) {
            stat("\(t.displayMax)", "máx")
            Divider().overlay(Color.velLine)
            stat("\(t.displayAvg)", "média")
            Divider().overlay(Color.velLine)
            stat(t.displayDist, t.unit.distLabel)
            Divider().overlay(Color.velLine)
            stat(t.displayTime, "tempo")
        }
        .frame(height: 64)
        .overlay(alignment: .top) { Rectangle().fill(Color.velLine).frame(height: 1) }
    }

    private func stat(_ value: String, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.system(size: 24, weight: .bold)).monospacedDigit()
            Text(label).font(.footnote).foregroundStyle(Color.velDim)
        }
        .frame(maxWidth: .infinity)
    }

    /// Um toque começa uma contagem regressiva; a ação só acontece ao fim dela.
    /// Tocar de novo durante a contagem cancela.
    private var startButton: some View {
        Button(action: toggleStart) {
            let base: Color = t.running ? Color(hex: 0x1C2428) : Color.velAcc
            let fg: Color = t.running ? .white : Color(hex: 0x002200)
            TimelineView(.animation(paused: pendingSince == nil)) { ctx in
                let left = pendingSince.map { max(0, confirmDelay - ctx.date.timeIntervalSince($0)) }
                Text(buttonTitle(left: left))
                    .font(.headline).monospacedDigit()
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background {
                        // a barra diminui até a confirmação; fica no fundo para ter a altura do texto
                        GeometryReader { g in
                            ZStack(alignment: .leading) {
                                RoundedRectangle(cornerRadius: 14).fill(left == nil ? base : base.opacity(0.35))
                                if let left {
                                    RoundedRectangle(cornerRadius: 14).fill(base)
                                        .frame(width: g.size.width * left / confirmDelay)
                                }
                            }
                        }
                    }
                .foregroundStyle(fg)
            }
        }
        .accessibilityHint(pendingSince == nil ? "Confirma após \(Int(confirmDelay)) segundos" : "Toque para cancelar")
        .padding(.horizontal, 16).padding(.top, 8).padding(.bottom, 4)
        .alert("Localização negada", isPresented: Binding(get: { t.authDenied && !t.running }, set: { if !$0 { t.dismissAuthAlert() } })) {
            Button("Abrir Ajustes") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            Button("Fechar", role: .cancel) {}
        } message: {
            Text("Libere a localização para o Velocímetro nos Ajustes do iPhone.")
        }
    }
}

extension ContentView {
    fileprivate func buttonTitle(left: TimeInterval?) -> String {
        let action = t.running ? "Parar viagem" : "Iniciar viagem"
        guard let left else { return action }
        let verb = t.running ? "Parando" : "Iniciando"
        return "\(verb) em \(Int(left.rounded(.up))) · toque para cancelar"
    }

    fileprivate func toggleStart() {
        if pendingSince != nil {
            cancelPending()
            return
        }
        let wasRunning = t.running
        pendingSince = Date()
        pendingTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(confirmDelay))
            guard !Task.isCancelled, pendingSince != nil else { return }
            pendingSince = nil
            pendingTask = nil
            guard t.running == wasRunning else { return }
            wasRunning ? t.stop() : t.start()
            UINotificationFeedbackGenerator().notificationOccurred(.success)
        }
    }

    fileprivate func cancelPending() {
        pendingTask?.cancel()
        pendingTask = nil
        pendingSince = nil
    }
}

/// Contador até a assinatura do app vencer (perfil gratuito do Xcode dura 7 dias).
struct ExpiryBadge: View {
    var body: some View {
        if let p = ProvisioningInfo.current {
            TimelineView(.periodic(from: .now, by: 60)) { ctx in
                let left = p.remaining(from: ctx.date)
                let color: Color = left < 86400 ? .velBad : (left < 2 * 86400 ? .velWarn : .velDim)
                Label(p.countdown(from: ctx.date), systemImage: "hourglass")
                    .font(.caption.weight(.semibold)).monospacedDigit()
                    .foregroundStyle(color)
                    .padding(.horizontal, 8).frame(minHeight: 28)
                    .overlay(Capsule().stroke(color.opacity(0.5)))
                    .accessibilityLabel("App expira em \(p.countdown(from: ctx.date))")
            }
        }
    }
}

struct SettingsView: View, Equatable {
    /// Sem observar: cada leitura do GPS redesenharia os menus abertos e o toque se perderia.
    let t: SpeedTracker
    @State private var limitMode: Int
    @State private var unit: SpeedUnit
    @AppStorage("telemetry") private var telemetry = false
    @AppStorage("widgetInfo1") private var widgetInfo1 = WidgetInfo.defaults[0]
    @AppStorage("widgetInfo2") private var widgetInfo2 = WidgetInfo.defaults[1]

    /// Com .equatable(), a tela principal se redesenha sem redesenhar os Ajustes junto.
    nonisolated static func == (a: SettingsView, b: SettingsView) -> Bool { a.t === b.t }

    init(t: SpeedTracker) {
        self.t = t
        _limitMode = State(initialValue: t.limitMode)
        _unit = State(initialValue: t.unit)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Limite", selection: $limitMode) {
                        Text("Auto").tag(-1)
                        Text("Off").tag(0)
                        ForEach([40, 60, 80, 100, 110], id: \.self) { Text("\($0)").tag($0) }
                    }
                } header: { Text("Limite de velocidade") } footer: {
                    Text("“Auto” usa o limite cadastrado no OpenStreetMap. Quando a via não tem limite cadastrado, o app estima pelo tipo de via (CTB) e mostra a placa com borda tracejada. Sempre obedeça à sinalização. Rua e limite: © colaboradores do OpenStreetMap.")
                }
                Section("Unidade") {
                    Picker("Unidade", selection: $unit) {
                        ForEach(SpeedUnit.allCases, id: \.self) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                }
                Section("Viagem") {
                    NavigationLink {
                        TripHistoryView(t: t)
                    } label: {
                        Label("Histórico de viagens", systemImage: "clock.arrow.circlepath")
                    }
                    Button("Zerar máx, média e distância", role: .destructive) { t.resetTrip() }
                }
                Section {
                    Picker("Primeira", selection: $widgetInfo1) {
                        ForEach(WidgetInfo.allCases, id: \.self) { Text($0.label).tag($0) }
                    }
                    Picker("Segunda", selection: $widgetInfo2) {
                        ForEach(WidgetInfo.allCases, id: \.self) { Text($0.label).tag($0) }
                    }
                } header: { Text("CarPlay e Apple Watch") } footer: {
                    Text("As duas informações mostradas ao lado da velocidade. Força G, altitude e temperatura ligam os sensores do iPhone durante a viagem.")
                }
                Section {
                    Toggle("Telemetria", isOn: $telemetry)
                } footer: {
                    Text("Mostra um botão na tela principal que abre o painel para nerds: força G, altitude, barômetro, GPS bruto e estado térmico do iPhone.")
                }
                if let p = ProvisioningInfo.current {
                    Section {
                        LabeledContent("Expira em", value: p.countdown())
                        LabeledContent("Data", value: p.expiration.formatted(date: .abbreviated, time: .shortened))
                    } header: { Text("Assinatura do app") } footer: {
                        Text("Instalado pelo Xcode com o time gratuito, o app vale 7 dias. Antes de vencer, conecte o iPhone e rode de novo pelo Xcode (⌘R).")
                    }
                }
            }
            .onChange(of: limitMode) { t.limitMode = limitMode }
            .onChange(of: unit) { t.unit = unit }
            .navigationTitle("Ajustes")
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}
