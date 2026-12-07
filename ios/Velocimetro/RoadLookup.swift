import CoreLocation
import Foundation

/// Rua atual e limite de velocidade da via, vindos do OpenStreetMap (Nominatim).
struct RoadInfo: Equatable {
    var name: String = ""
    var area: String = ""
    var limitKmh: Int?
    var estimated: Bool = false
}

@MainActor
final class RoadLookup {
    private var lastLocation: CLLocation?
    private var lastTime: Date = .distantPast
    private var busy = false

    /// Limites padrão do CTB (art. 61), usados quando a via não tem maxspeed no OSM.
    private static let ctb: [String: Int] = [
        "motorway": 110, "motorway_link": 80, "trunk": 80, "trunk_link": 60,
        "primary": 60, "primary_link": 40, "secondary": 60, "secondary_link": 40,
        "tertiary": 40, "tertiary_link": 40, "unclassified": 30, "residential": 30,
        "living_street": 30, "service": 30, "road": 30,
    ]

    /// Consulta no máximo a cada 5 s e só depois de andar 35 m (ou a cada 60 s parado),
    /// para respeitar a política de uso do Nominatim.
    func shouldLookup(_ loc: CLLocation) -> Bool {
        guard !busy, loc.horizontalAccuracy >= 0, loc.horizontalAccuracy <= 60 else { return false }
        let dt = Date().timeIntervalSince(lastTime)
        guard let last = lastLocation else { return true }
        if dt >= 60 { return true }
        return dt >= 5 && loc.distance(from: last) >= 35
    }

    func lookup(_ loc: CLLocation) async -> RoadInfo? {
        busy = true
        lastLocation = loc
        lastTime = Date()
        defer { busy = false }
        return await Self.fetch(loc)
    }

    /// Endereço curto para o histórico: "Av. Paulista · Bela Vista · São Paulo".
    static func address(for loc: CLLocation) async -> String? {
        guard let info = await fetch(loc) else { return nil }
        let parts = [info.name, info.area].filter { !$0.isEmpty }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private static func fetch(_ loc: CLLocation) async -> RoadInfo? {
        var comps = URLComponents(string: "https://nominatim.openstreetmap.org/reverse")!
        comps.queryItems = [
            .init(name: "format", value: "jsonv2"),
            .init(name: "lat", value: String(format: "%.6f", loc.coordinate.latitude)),
            .init(name: "lon", value: String(format: "%.6f", loc.coordinate.longitude)),
            .init(name: "zoom", value: "17"),
            .init(name: "addressdetails", value: "1"),
            .init(name: "extratags", value: "1"),
            .init(name: "accept-language", value: "pt-BR"),
        ]
        var req = URLRequest(url: comps.url!, timeoutInterval: 8)
        req.setValue("VelocimetroGPS-iOS/1.0", forHTTPHeaderField: "User-Agent")

        guard let result = try? await URLSession.shared.data(for: req),
              (result.1 as? HTTPURLResponse)?.statusCode == 200,
              let j = try? JSONSerialization.jsonObject(with: result.0) as? [String: Any]
        else { return nil }

        let a = j["address"] as? [String: Any] ?? [:]
        let x = j["extratags"] as? [String: Any] ?? [:]
        let category = j["category"] as? String
        let type = j["type"] as? String ?? ""
        let isRoad = category == "highway"
        let s: (String) -> String? = { k in (a[k] as? String).flatMap { $0.isEmpty ? nil : $0 } }

        var info = RoadInfo()
        let jName = (j["name"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        info.name = (isRoad ? jName : nil) ?? s("road") ?? s("pedestrian") ?? s("footway") ?? jName ?? ""
        let bairro = s("suburb") ?? s("neighbourhood") ?? s("city_district") ?? s("quarter")
        let cidade = s("city") ?? s("town") ?? s("village") ?? s("municipality")
        info.area = [bairro, cidade].compactMap { $0 }.joined(separator: " · ")

        var lim = parseMax(x["maxspeed"] as? String)
        if lim == nil {
            let f = parseMax(x["maxspeed:forward"] as? String)
            let b = parseMax(x["maxspeed:backward"] as? String)
            if f != nil || b != nil { lim = min(f ?? .max, b ?? .max) }
        }
        if lim == nil, isRoad, s("country_code") == "br", let est = ctb[type] {
            lim = est
            info.estimated = true
        }
        info.limitKmh = lim
        return info
    }

    /// "50" → 50 km/h, "30 mph" → 48 km/h, "BR:urban"/"none" → nil.
    static func parseMax(_ v: String?) -> Int? {
        guard let v, let r = v.range(of: #"\d+(\.\d+)?"#, options: .regularExpression),
              let n = Double(v[r]) else { return nil }
        return v.lowercased().contains("mph") ? Int((n * 1.609344).rounded()) : Int(n)
    }
}
