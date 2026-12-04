import ActivityKit
import Foundation

/// Dados da Live Activity, mostrada na tela bloqueada, na Dynamic Island e no CarPlay (iOS 26).
struct SpeedActivityAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        var speed: Int
        var limit: Int?
        var limitEstimated: Bool
        var road: String
        var unit: String

        var isOver: Bool { if let limit { return speed > limit } else { return false } }
        /// Fração de 0 a 1 da velocidade em relação ao limite.
        var fraction: Double {
            guard let limit, limit > 0 else { return 0 }
            return min(1, Double(speed) / Double(limit))
        }
    }
}
