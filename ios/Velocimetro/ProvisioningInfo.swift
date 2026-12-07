import Foundation

/// Lê a validade do perfil de assinatura (embedded.mobileprovision) que o Xcode coloca no app.
/// No time pessoal (gratuito) o perfil vale 7 dias; depois disso o iOS não abre mais o app
/// e é preciso instalar de novo pelo Xcode. No simulador e em builds da App Store não há perfil.
struct ProvisioningInfo {
    let expiration: Date
    let name: String
    let teamName: String

    static let current: ProvisioningInfo? = load()

    private static func load() -> ProvisioningInfo? {
        #if DEBUG
        // Para testar o visual no simulador, que não tem perfil: `-fakeExpiryHours 30`
        let args = ProcessInfo.processInfo.arguments
        if let i = args.firstIndex(of: "-fakeExpiryHours"), i + 1 < args.count, let h = Double(args[i + 1]) {
            return ProvisioningInfo(expiration: Date().addingTimeInterval(h * 3600), name: "Simulado", teamName: "Simulador")
        }
        #endif
        guard let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
              let data = try? Data(contentsOf: url) else { return nil }
        // O arquivo é um plist em XML dentro de uma assinatura CMS: basta recortar o XML.
        guard let start = data.range(of: Data("<?xml".utf8)),
              let end = data.range(of: Data("</plist>".utf8), in: start.lowerBound..<data.endIndex)
        else { return nil }
        let xml = data.subdata(in: start.lowerBound..<end.upperBound)
        guard let plist = try? PropertyListSerialization.propertyList(from: xml, format: nil) as? [String: Any],
              let exp = plist["ExpirationDate"] as? Date else { return nil }
        return ProvisioningInfo(expiration: exp,
                                name: plist["Name"] as? String ?? "",
                                teamName: plist["TeamName"] as? String ?? "")
    }

    func remaining(from now: Date = Date()) -> TimeInterval { expiration.timeIntervalSince(now) }

    /// "6d 14h", "9h 12min", "expirado"
    func countdown(from now: Date = Date()) -> String {
        let s = Int(remaining(from: now))
        guard s > 0 else { return "expirado" }
        let d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60
        if d > 0 { return "\(d)d \(h)h" }
        if h > 0 { return "\(h)h \(m)min" }
        return "\(m)min"
    }
}
