import SwiftUI

/// Mostrador em arco, igual ao da versão web: 250° de arco, faixa azul→vermelho, ponteiro laranja
/// e marcador vermelho no limite. Desenhado num espaço de 400×320 e escalado.
struct GaugeView: View, Animatable {
    var value: Double          // velocidade na unidade atual (animada)
    var maxValue: Double
    var limit: Int?
    var number: Int
    var unitLabel: String
    var over: Bool

    var animatableData: Double {
        get { value }
        set { value = newValue }
    }

    static let gradient = Gradient(stops: [
        .init(color: Color(hex: 0x1E5BFF), location: 0),
        .init(color: Color(hex: 0x3AA8FF), location: 0.3),
        .init(color: Color(hex: 0x8B3CFF), location: 0.55),
        .init(color: Color(hex: 0xFF2A6D), location: 0.8),
        .init(color: Color(hex: 0xFF3B1F), location: 1),
    ])

    private let a0 = -125.0, a1 = 125.0

    private func angle(_ v: Double) -> Double { a0 + (a1 - a0) * min(1, max(0, v / maxValue)) }

    var body: some View {
        GeometryReader { geo in
            let k = min(geo.size.width / 400, geo.size.height / 320)
            let ox = (geo.size.width - 400 * k) / 2
            let oy = (geo.size.height - 320 * k) / 2
            ZStack {
                Canvas { ctx, _ in
                    ctx.translateBy(x: ox, y: oy)
                    ctx.scaleBy(x: k, y: k)
                    draw(&ctx)
                }
                VStack(spacing: 2 * k) {
                    Text("\(number)")
                        .font(.system(size: 92 * k, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .foregroundStyle(over ? Color(hex: 0xFF4D4D) : Color(hex: 0xF4F6FB))
                        .contentTransition(.numericText())
                    Text(unitLabel.uppercased())
                        .font(.system(size: 17 * k, weight: .medium))
                        .tracking(3 * k)
                        .foregroundStyle(Color(hex: 0x9AA6C0))
                }
                .position(x: ox + 200 * k, y: oy + 212 * k)
            }
        }
        .aspectRatio(400 / 320, contentMode: .fit)
        .accessibilityElement()
        .accessibilityLabel("\(number) \(unitLabel)")
    }

    private func pt(_ r: Double, _ a: Double) -> CGPoint {
        let t = a * .pi / 180
        return CGPoint(x: 200 + r * sin(t), y: 200 - r * cos(t))
    }

    private func arc(_ r: Double, _ from: Double, _ to: Double) -> Path {
        var p = Path()
        // Ângulos do SwiftUI: 0 = direita; o nosso 0 = para cima.
        p.addArc(center: CGPoint(x: 200, y: 200), radius: r,
                 startAngle: .degrees(from - 90), endAngle: .degrees(to - 90), clockwise: false)
        return p
    }

    private func draw(_ ctx: inout GraphicsContext) {
        let white = Color.white
        // anel externo
        var glow = ctx
        glow.addFilter(.shadow(color: white.opacity(0.5), radius: 4))
        glow.stroke(arc(182, a0 - 4, a1 + 4), with: .color(white.opacity(0.55)), lineWidth: 2)

        // marcações
        let major = 20.0, minor = 10.0
        var v = 0.0
        while v <= maxValue + 0.01 {
            let a = angle(v)
            let isMajor = v.truncatingRemainder(dividingBy: major) == 0
            let isMid = !isMajor && v.truncatingRemainder(dividingBy: minor) == 0
            var p = Path()
            p.move(to: pt(isMajor ? 158 : isMid ? 164 : 168, a))
            p.addLine(to: pt(174, a))
            ctx.stroke(p, with: .color(white.opacity(isMajor ? 1 : 0.7)),
                       style: StrokeStyle(lineWidth: isMajor ? 3.5 : isMid ? 2 : 1.2, lineCap: .round))
            v += minor / 2
        }

        // faixa e progresso
        ctx.stroke(arc(140, a0, a1), with: .color(Color(hex: 0x0B1022)), lineWidth: 32)
        if value > 0 {
            var g = ctx
            g.addFilter(.shadow(color: Color(hex: 0x3AA8FF).opacity(0.6), radius: 6))
            g.opacity = 0.92
            g.stroke(arc(140, a0, angle(value)),
                     with: .linearGradient(Self.gradient, startPoint: CGPoint(x: 40, y: 0), endPoint: CGPoint(x: 360, y: 0)),
                     lineWidth: 32)
        }

        // números
        v = 0
        while v <= maxValue + 0.01 {
            let p = pt(140, angle(v))
            ctx.draw(Text("\(Int(v))").font(.system(size: 21, weight: .bold).italic()).foregroundStyle(white), at: p)
            v += major
        }

        // marcador do limite
        if let limit {
            let a = angle(Double(limit))
            var m = ctx
            m.addFilter(.shadow(color: .red, radius: 4))
            var tri = Path()
            tri.move(to: pt(200, a - 3.2)); tri.addLine(to: pt(200, a + 3.2)); tri.addLine(to: pt(185, a)); tri.closeSubpath()
            m.fill(tri, with: .color(Color(hex: 0xFF3B3B)))
            var ln = Path(); ln.move(to: pt(182, a)); ln.addLine(to: pt(142, a))
            m.stroke(ln, with: .color(Color(hex: 0xFF3B3B)), style: StrokeStyle(lineWidth: 4, lineCap: .round))
        }

        // disco central
        let disk = Path(ellipseIn: CGRect(x: 104, y: 104, width: 192, height: 192))
        ctx.fill(disk, with: .radialGradient(Gradient(colors: [Color(hex: 0x0E1630), Color(hex: 0x02040A)]),
                                             center: CGPoint(x: 200, y: 190), startRadius: 0, endRadius: 115))
        var rim = ctx
        rim.addFilter(.shadow(color: Color(hex: 0x2F7BFF).opacity(0.8), radius: 5))
        rim.stroke(Path(ellipseIn: CGRect(x: 102, y: 102, width: 196, height: 196)),
                   with: .linearGradient(Gradient(colors: [Color(hex: 0x2F7BFF), Color(hex: 0x8B3CFF)]),
                                         startPoint: CGPoint(x: 102, y: 102), endPoint: CGPoint(x: 298, y: 298)),
                   lineWidth: 3)

        // ponteiro
        var n = ctx
        n.translateBy(x: 200, y: 200)
        n.rotate(by: .degrees(angle(value)))
        n.addFilter(.shadow(color: Color(hex: 0xFF7A1A), radius: 5))
        var needle = Path()
        needle.move(to: CGPoint(x: 0, y: -180)); needle.addLine(to: CGPoint(x: 5, y: -118))
        needle.addLine(to: CGPoint(x: 0, y: -108)); needle.addLine(to: CGPoint(x: -5, y: -118)); needle.closeSubpath()
        n.fill(needle, with: .color(Color(hex: 0xFF7A1A)))
    }
}
