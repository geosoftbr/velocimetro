import ActivityKit
import SwiftUI
import WidgetKit

@main
struct VelocimetroWidgetBundle: WidgetBundle {
    var body: some Widget {
        SpeedLiveActivity()
    }
}

/// Live Activity da viagem. O tamanho .small é o usado pelo CarPlay (iOS 26) e pelo Apple Watch
/// (a Apple não diz ao widget qual dos dois está mostrando); o .medium é o da tela bloqueada do iPhone.
struct SpeedLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: SpeedActivityAttributes.self) { context in
            SpeedActivityView(state: context.state)
                .activityBackgroundTint(Color.black)
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            let s = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("\(s.speed)")
                            .font(.system(size: 40, weight: .bold, design: .rounded)).monospacedDigit()
                            .foregroundStyle(s.isOver ? Color.velBad : .white)
                        Text(s.unit).font(.caption2).foregroundStyle(Color.velDim)
                    }
                }
                DynamicIslandExpandedRegion(.trailing) {
                    LimitSign(limit: s.limit, estimated: s.limitEstimated, size: 48)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 6) {
                        Text(s.road).font(.subheadline.weight(.semibold)).lineLimit(1)
                        LimitBar(state: s).frame(height: 8)
                    }
                }
            } compactLeading: {
                Text("\(s.speed)").bold().monospacedDigit()
                    .foregroundStyle(s.isOver ? Color.velBad : .white)
            } compactTrailing: {
                Text(s.limit.map(String.init) ?? s.unit)
                    .font(.caption.bold())
                    .foregroundStyle(s.limit == nil ? Color.velDim : Color(hex: 0xFF5A5A))
            } minimal: {
                Text("\(s.speed)").bold().monospacedDigit()
                    .foregroundStyle(s.isOver ? Color.velBad : .white)
            }
        }
        .supplementalActivityFamilies([.small])
    }
}

struct SpeedActivityView: View {
    let state: SpeedActivityAttributes.ContentState
    @Environment(\.activityFamily) private var family

    var body: some View {
        switch family {
        case .small: small
        default: medium
        }
    }

    /// CarPlay / Apple Watch (mesmo formato .small): velocidade grande, telemetria compacta no meio,
    /// placa do limite, barra até o limite e nome da via.
    private var small: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .center, spacing: 8) {
                VStack(alignment: .leading, spacing: -4) {
                    Text("\(state.speed)")
                        .font(.system(size: 44, weight: .bold, design: .rounded)).monospacedDigit()
                        .foregroundStyle(state.isOver ? Color.velBad : .white)
                        .minimumScaleFactor(0.6)
                    Text(state.unit).font(.caption2.weight(.semibold)).foregroundStyle(Color.velDim)
                }
                .layoutPriority(2)
                telemetry
                    .frame(maxWidth: .infinity, alignment: .leading)
                LimitSign(limit: state.limit, estimated: state.limitEstimated, size: 40)
                    .layoutPriority(2)
            }
            LimitBar(state: state).frame(height: 6)
            Text(state.road).font(.caption2.weight(.semibold)).lineLimit(1).foregroundStyle(.white.opacity(0.85))
        }
        .padding(10)
    }

    /// Bloco compacto entre a velocidade e a placa: G, altitude e temperatura em cima,
    /// cronômetro e distância da viagem embaixo. Some se não houver nada para mostrar.
    @ViewBuilder private var telemetry: some View {
        let hasMetrics = state.gForce != nil || state.altitude != nil || state.thermal != nil
        let hasTrip = state.startedAt != nil || state.distance != nil
        if hasMetrics || hasTrip {
            VStack(alignment: .leading, spacing: 2) {
                if hasMetrics {
                    HStack(alignment: .top, spacing: 6) {
                        if let g = state.gForce {
                            metric("G", String(format: "%.2f", g).replacingOccurrences(of: ".", with: ","),
                                   g >= 0.4 ? .velWarn : .white)
                        }
                        if let a = state.altitude { metric("ALT", "\(a) m", .white) }
                        if let th = state.thermal { metric("TEMP", th, thermalColor) }
                    }
                }
                if hasTrip {
                    HStack(spacing: 6) {
                        if let start = state.startedAt {
                            Label { Text(start, style: .timer).monospacedDigit() } icon: { Image(systemName: "timer") }
                        }
                        Spacer(minLength: 0)
                        if let d = state.distance {
                            Label(d, systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                        }
                    }
                    .font(.system(size: 8, weight: .semibold)).foregroundStyle(Color.velDim)
                    .labelStyle(.titleAndIcon).lineLimit(1).minimumScaleFactor(0.7)
                }
            }
            .padding(.horizontal, 5).padding(.vertical, 3)
            .overlay(RoundedRectangle(cornerRadius: 4).stroke(Color.white.opacity(0.12), lineWidth: 1))
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func metric(_ label: String, _ value: String, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(label).font(.system(size: 7, weight: .semibold)).foregroundStyle(Color.velDim)
            Text(value).font(.system(size: 12, weight: .bold, design: .rounded)).monospacedDigit()
                .foregroundStyle(color).lineLimit(1).minimumScaleFactor(0.6)
        }
    }

    private var thermalColor: Color {
        switch state.thermalLevel { case 0: .velAcc; case 1: .velWarn; default: .velBad }
    }

    /// Tela bloqueada do iPhone.
    private var medium: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: -6) {
                Text("\(state.speed)")
                    .font(.system(size: 56, weight: .bold, design: .rounded)).monospacedDigit()
                    .foregroundStyle(state.isOver ? Color.velBad : .white)
                Text(state.unit).font(.footnote.weight(.semibold)).foregroundStyle(Color.velDim)
            }
            VStack(alignment: .leading, spacing: 8) {
                Text(state.road).font(.headline).lineLimit(1)
                LimitBar(state: state).frame(height: 10)
                Text(caption).font(.caption).foregroundStyle(Color.velDim)
            }
            LimitSign(limit: state.limit, estimated: state.limitEstimated, size: 54)
        }
        .padding(16)
    }

    private var caption: String {
        guard let lim = state.limit else { return "sem limite definido" }
        if state.speed > lim { return "\(state.speed - lim) acima do limite" }
        return "faltam \(lim - state.speed)" + (state.limitEstimated ? " · limite estimado" : "")
    }
}

/// Barra que enche até o limite: verde, amarela a partir de 90% e vermelha acima.
struct LimitBar: View {
    let state: SpeedActivityAttributes.ContentState

    var body: some View {
        let frac = state.limit == nil ? 0 : state.fraction
        let color: Color = state.isOver ? .velBad : (frac >= 0.9 ? .velWarn : .velAcc)
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.15))
                Capsule().fill(color).frame(width: max(0, g.size.width * frac))
            }
        }
    }
}
