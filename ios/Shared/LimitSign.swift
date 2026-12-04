import SwiftUI

/// Placa de limite de velocidade (círculo vermelho, fundo branco). Borda tracejada quando o limite é estimado.
struct LimitSign: View {
    var limit: Int?
    var estimated: Bool = false
    var size: CGFloat = 68

    var body: some View {
        let border = size * 0.1
        ZStack {
            Circle().fill(.white)
            Circle()
                .inset(by: border / 2)
                .stroke(Color(hex: 0xD62828),
                        style: StrokeStyle(lineWidth: border, dash: estimated ? [border * 0.9, border * 0.6] : []))
            Text(limit.map(String.init) ?? "–")
                .font(.system(size: size * ((limit ?? 0) >= 100 ? 0.32 : 0.38), weight: .bold, design: .rounded))
                .foregroundStyle(Color(hex: 0x111111))
                .minimumScaleFactor(0.5)
        }
        .frame(width: size, height: size)
        .opacity(limit == nil ? 0.3 : 1)
        .accessibilityLabel(limit.map { "Limite \($0)\(estimated ? ", estimado" : "")" } ?? "Sem limite")
    }
}
