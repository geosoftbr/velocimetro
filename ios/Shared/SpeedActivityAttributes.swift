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
        // Duas informações escolhidas nos Ajustes (layout do CarPlay e do Apple Watch)
        var info: [InfoSlot] = []

        var isOver: Bool { if let limit { return speed > limit } else { return false } }
        /// Fração de 0 a 1 da velocidade em relação ao limite.
        var fraction: Double {
            guard let limit, limit > 0 else { return 0 }
            return min(1, Double(speed) / Double(limit))
        }
    }
}

/// Informação que pode ocupar um dos dois espaços do widget no CarPlay e no Apple Watch.
enum WidgetInfo: String, CaseIterable, Codable, Hashable {
    case none, time, distance, gForce, altitude, thermal

    static let slotKeys = ["widgetInfo1", "widgetInfo2"]
    static let defaults: [WidgetInfo] = [.time, .distance]

    var label: String {
        switch self {
        case .none: "Nada"
        case .time: "Tempo de viagem"
        case .distance: "Distância"
        case .gForce: "Força G"
        case .altitude: "Altitude"
        case .thermal: "Temperatura do iPhone"
        }
    }

    var icon: String {
        switch self {
        case .none: ""
        case .time: "timer"
        case .distance: "point.topleft.down.to.point.bottomright.curvepath"
        case .gForce: "gauge.with.dots.needle.50percent"
        case .altitude: "mountain.2"
        case .thermal: "thermometer.medium"
        }
    }

    /// Precisa dos sensores do aparelho (acelerômetro, barômetro) ligados durante a viagem.
    var needsSensors: Bool { self == .gForce || self == .altitude || self == .thermal }

    /// Escolhas atuais, lidas dos ajustes do app.
    static func selected(_ d: UserDefaults = .standard) -> [WidgetInfo] {
        zip(slotKeys, defaults).map { key, def in
            d.string(forKey: key).flatMap(WidgetInfo.init(rawValue:)) ?? def
        }
    }
}

/// Valor pronto para o widget: texto, ou início do cronômetro (contado pelo próprio sistema).
struct InfoSlot: Codable, Hashable {
    var kind: WidgetInfo
    var text: String = ""
    var since: Date? = nil
    var level: Int = 0               // 0 normal, 1 atenção, 2 alerta (cor)
}
