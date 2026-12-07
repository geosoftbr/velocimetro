import CoreLocation
import SwiftUI

/// Painel para nerds: tudo o que os sensores do iPhone estão dizendo, ao vivo.
struct NerdPanelView: View {
    @ObservedObject var t: SpeedTracker
    @ObservedObject var tel: Telemetry
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                gForceSection
                altitudeSection
                gpsSection
                deviceSection
                sensorsSection
                signingSection
            }
            .monospacedDigit()
            .navigationTitle("Painel para nerds")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("OK") { dismiss() } } }
        }
    }

    // MARK: Força G

    private var gForceSection: some View {
        Section {
            if tel.hasDeviceMotion {
                HStack(spacing: 20) {
                    GBall(x: tel.gDevice.x, y: tel.gDevice.y).frame(width: 110, height: 110)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(String(format: "%.2f g", tel.gHorizontal))
                            .font(.system(size: 34, weight: .bold))
                        Text("horizontal (arrancada, freio, curva)").font(.caption).foregroundStyle(Color.velDim)
                        Text(String(format: "pico %.2f g", tel.gPeak)).font(.subheadline.weight(.semibold))
                            .foregroundStyle(tel.gPeak > 0.4 ? Color.velWarn : Color.velAcc)
                    }
                }
                .padding(.vertical, 4)
                row("Vertical (buracos)", String(format: "%+.2f g", tel.gVertical))
                row("Total", String(format: "%.2f g", tel.gTotal))
                row("Eixos x / y / z", String(format: "%+.2f  %+.2f  %+.2f", tel.gDevice.x, tel.gDevice.y, tel.gDevice.z))
                Button("Zerar pico") { tel.resetPeak() }
            } else {
                unavailable("Acelerômetro indisponível neste aparelho")
            }
        } header: { Text("Força G") } footer: {
            Text("Aceleração sem a gravidade, separada em horizontal e vertical. Funciona com o iPhone em qualquer posição, desde que preso no suporte.")
        }
    }

    // MARK: Altitude

    private var altitudeSection: some View {
        Section {
            if let loc = t.fix, loc.verticalAccuracy >= 0 {
                row("GPS (nível do mar)", String(format: "%.0f m  ±%.0f", loc.altitude, loc.verticalAccuracy))
                row("GPS (elipsoide)", String(format: "%.0f m", loc.ellipsoidalAltitude))
            } else {
                row("GPS", t.fix != nil ? "sem altitude nesta leitura" : (t.running ? "aguardando sinal" : "inicie a viagem"))
            }
            if tel.hasAbsoluteAltitude {
                row("Barômetro + GPS", tel.absoluteAltitude.map { String(format: "%.1f m  ±%.0f", $0, tel.absoluteAccuracy ?? 0) } ?? "…")
            }
            if tel.hasBarometer {
                row("Pressão", tel.pressureKPa.map { String(format: "%.2f hPa", $0 * 10) } ?? "…")
                row("Variação desde que abriu", tel.relativeAltitude.map { String(format: "%+.1f m", $0) } ?? "…")
            } else {
                unavailable("Barômetro indisponível")
            }
            if let e = tel.altimeterError { Text(e).font(.footnote).foregroundStyle(Color.velBad) }
        } header: { Text("Altitude") }
    }

    // MARK: GPS

    private var gpsSection: some View {
        Section("GPS") {
            if let loc = t.fix {
                row("Latitude", String(format: "%.6f", loc.coordinate.latitude))
                row("Longitude", String(format: "%.6f", loc.coordinate.longitude))
                row("Precisão horizontal", String(format: "±%.0f m", loc.horizontalAccuracy))
                row("Velocidade bruta", loc.speed >= 0 ? String(format: "%.1f km/h  ±%.1f", loc.speed * 3.6, max(0, loc.speedAccuracy) * 3.6) : "—")
                row("Rumo", loc.course >= 0 ? String(format: "%.0f° %@", loc.course, Self.compass(loc.course)) : "—")
                row("Idade da leitura", String(format: "%.1f s", Date().timeIntervalSince(loc.timestamp)))
                if let info = loc.sourceInformation {
                    row("Origem", info.isProducedByAccessory ? "acessório externo" : (info.isSimulatedBySoftware ? "simulada" : "GPS do iPhone"))
                }
            } else {
                row("Sem leitura", t.running ? "aguardando sinal" : "inicie a viagem")
            }
        }
    }

    // MARK: Aparelho

    private var deviceSection: some View {
        Section {
            HStack {
                Text("Temperatura do aparelho")
                Spacer()
                Text(thermalText).foregroundStyle(thermalColor).bold()
            }
            row("Bateria", tel.battery >= 0 ? "\(Int((tel.battery * 100).rounded()))% · \(batteryText)" : "—")
            row("Modo de pouca energia", tel.lowPower ? "ligado" : "desligado")
        } header: { Text("Aparelho") } footer: {
            Text("O iPhone não tem sensor de temperatura ambiente acessível aos apps. O iOS informa só o estado térmico do próprio aparelho, que é o que importa no painel do carro, sob o sol.")
        }
    }

    // MARK: Sensores

    private var sensorsSection: some View {
        Section("Sensores disponíveis") {
            check("Acelerômetro", tel.hasAccelerometer)
            check("Giroscópio", tel.hasGyro)
            check("Magnetômetro (bússola)", tel.hasMagnetometer)
            check("Barômetro", tel.hasBarometer)
            check("Altitude absoluta", tel.hasAbsoluteAltitude)
            check("Termômetro ambiente", false)
        }
    }

    // MARK: Assinatura

    @ViewBuilder private var signingSection: some View {
        if let p = ProvisioningInfo.current {
            Section("Assinatura do app") {
                row("Expira em", p.countdown())
                row("Data", p.expiration.formatted(date: .abbreviated, time: .shortened))
                if !p.teamName.isEmpty { row("Time", p.teamName) }
            }
        }
    }

    // MARK: Auxiliares

    private func row(_ label: String, _ value: String) -> some View {
        HStack { Text(label); Spacer(); Text(value).foregroundStyle(Color.velDim) }
    }

    private func check(_ label: String, _ ok: Bool) -> some View {
        HStack {
            Text(label)
            Spacer()
            Image(systemName: ok ? "checkmark.circle.fill" : "xmark.circle")
                .foregroundStyle(ok ? Color.velAcc : Color.velDim)
        }
    }

    private func unavailable(_ text: String) -> some View {
        Text(text).foregroundStyle(Color.velDim)
    }

    private var thermalText: String { tel.thermalText }
    private var thermalColor: Color { tel.thermalColor }

    private var batteryText: String {
        switch tel.batteryState {
        case .charging: "carregando"
        case .full: "cheia"
        case .unplugged: "na bateria"
        default: "—"
        }
    }

    private static func compass(_ deg: Double) -> String {
        let dirs = ["N", "NE", "L", "SE", "S", "SO", "O", "NO"]
        return dirs[Int((deg / 45).rounded()) % 8]
    }
}

/// "Bolinha" de força G: o ponto se desloca para onde o aparelho está sendo acelerado.
private struct GBall: View {
    let x: Double, y: Double
    private let range = 1.0 // g na borda

    var body: some View {
        GeometryReader { g in
            let r = min(g.size.width, g.size.height) / 2
            let c = CGPoint(x: g.size.width / 2, y: g.size.height / 2)
            let dx = max(-1, min(1, x / range)) * r
            let dy = max(-1, min(1, -y / range)) * r
            ZStack {
                Circle().stroke(Color.velLine)
                Circle().stroke(Color.velLine).frame(width: r, height: r)
                Path { p in
                    p.move(to: CGPoint(x: c.x - r, y: c.y)); p.addLine(to: CGPoint(x: c.x + r, y: c.y))
                    p.move(to: CGPoint(x: c.x, y: c.y - r)); p.addLine(to: CGPoint(x: c.x, y: c.y + r))
                }
                .stroke(Color.velLine, lineWidth: 0.5)
                Circle().fill(Color.velAcc).frame(width: 14, height: 14)
                    .shadow(color: Color.velAcc.opacity(0.8), radius: 6)
                    .position(x: c.x + dx, y: c.y + dy)
                    .animation(.linear(duration: 0.1), value: dx)
            }
        }
    }
}

extension Telemetry {
    var thermalText: String {
        switch thermal {
        case .nominal: "normal"
        case .fair: "morno"
        case .serious: "quente"
        case .critical: "crítico"
        @unknown default: "—"
        }
    }

    var thermalColor: Color {
        switch thermal {
        case .nominal: .velAcc
        case .fair: .velWarn
        default: .velBad
        }
    }
}

/// Faixa compacta com a telemetria, no espaço entre a rua e o mostrador. Toque abre o painel completo.
struct TelemetryStrip: View {
    @ObservedObject var tel: Telemetry
    let fix: CLLocation?

    var body: some View {
        HStack(spacing: 0) {
            tile("FORÇA G",
                 tel.hasDeviceMotion ? String(format: "%.2f", tel.gHorizontal) : "—",
                 tel.hasDeviceMotion ? String(format: "pico %.2f", tel.gPeak) : "sem sensor",
                 tel.gHorizontal > 0.4 ? .velWarn : .white)
            divider
            tile("ALTITUDE", altitude.value, altitude.source, .white)
            divider
            tile("PRESSÃO",
                 tel.pressureKPa.map { String(format: "%.0f", $0 * 10) } ?? "—",
                 tel.hasBarometer ? "hPa" : "sem sensor", .white)
            divider
            tile("APARELHO", tel.thermalText,
                 tel.battery >= 0 ? "bateria \(Int((tel.battery * 100).rounded()))%" : " ",
                 tel.thermalColor)
        }
        .padding(.vertical, 10)
        .background(Color(hex: 0x0B0F12), in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color.velLine))
        .monospacedDigit()
        .contentShape(Rectangle())
    }

    private var altitude: (value: String, source: String) {
        if let a = tel.absoluteAltitude { return (String(format: "%.0f m", a), "barômetro") }
        if let f = fix, f.verticalAccuracy >= 0 { return (String(format: "%.0f m", f.altitude), String(format: "GPS ±%.0f", f.verticalAccuracy)) }
        return ("—", "sem leitura")
    }

    private var divider: some View { Rectangle().fill(Color.velLine).frame(width: 1, height: 34) }

    private func tile(_ label: String, _ value: String, _ sub: String, _ color: Color) -> some View {
        VStack(spacing: 2) {
            Text(label).font(.system(size: 10, weight: .semibold)).tracking(0.6).foregroundStyle(Color.velDim)
            Text(value).font(.system(size: 20, weight: .bold)).foregroundStyle(color)
                .lineLimit(1).minimumScaleFactor(0.6)
            Text(sub).font(.system(size: 11)).foregroundStyle(Color.velDim).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity)
    }
}
