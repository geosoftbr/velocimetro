import SwiftUI

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255, opacity: opacity)
    }

    static let velAcc = Color(hex: 0x38E1A0)
    static let velWarn = Color(hex: 0xFFB020)
    static let velBad = Color(hex: 0xFF4D4D)
    static let velDim = Color(hex: 0x7C8790)
    static let velLine = Color(hex: 0x1C2226)
}
