import CoreLocation
import Foundation
import Security

/// Uma viagem: onde e quando começou, onde e quando terminou.
struct TripRecord: Codable, Identifiable, Hashable {
    struct Place: Codable, Hashable {
        var lat: Double
        var lon: Double
        var accuracy: Double
        var address: String = ""

        init(_ loc: CLLocation) {
            lat = loc.coordinate.latitude
            lon = loc.coordinate.longitude
            accuracy = loc.horizontalAccuracy
        }

        var coordinate: CLLocationCoordinate2D { .init(latitude: lat, longitude: lon) }
        var location: CLLocation { CLLocation(latitude: lat, longitude: lon) }
    }

    var id = UUID()
    var startedAt = Date()
    var endedAt: Date?
    var start: Place?
    var end: Place?
    var distance: Double = 0   // m
    var maxSpeed: Double = 0   // m/s

    /// Última vez em que a viagem foi gravada. Nil só em registros de versões antigas.
    var updatedAt: Date?

    /// A viagem é gravada a cada 30 s; depois disto sem gravar, conta como interrompida.
    static let staleAfter: TimeInterval = 5 * 60

    /// Sem fim e sem atividade recente: o app foi encerrado no meio da viagem.
    var interrupted: Bool {
        endedAt == nil && Date().timeIntervalSince(updatedAt ?? .distantPast) > Self.staleAfter
    }
    var inProgress: Bool { endedAt == nil && !interrupted }
    /// Até o fim, até agora (em andamento) ou até a última gravação (interrompida; nil se não se sabe).
    var duration: TimeInterval? {
        (endedAt ?? (interrupted ? updatedAt : Date()))?.timeIntervalSince(startedAt)
    }
}

/// Guarda as viagens no Keychain com sincronização pelo iCloud (Keychain do iCloud).
///
/// - Criptografia de ponta a ponta: nem a Apple consegue ler.
/// - Só este app (mesmo time e Bundle ID) tem acesso aos itens; eles não aparecem no app Senhas.
/// - Sincroniza entre os aparelhos da mesma conta iCloud que tenham "Senhas e Chaves" ligado.
/// - Funciona com o time gratuito do Xcode, ao contrário do CloudKit, que exige conta paga.
enum TripStore {
    private static let service = "com.geosoftbr.velocimetro.trips"

    enum StoreError: LocalizedError {
        case keychain(OSStatus)
        var errorDescription: String? {
            if case .keychain(let s) = self {
                return (SecCopyErrorMessageString(s, nil) as String?) ?? "Erro do Keychain \(s)"
            }
            return nil
        }
    }

    private static func baseQuery(_ id: UUID? = nil) -> [String: Any] {
        var q: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrSynchronizable as String: kCFBooleanTrue!,
        ]
        if let id { q[kSecAttrAccount as String] = id.uuidString }
        return q
    }

    static func save(_ r: TripRecord) throws {
        let data = try JSONEncoder().encode(r)
        let attrs: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrLabel as String: "Viagem \(r.startedAt.formatted(date: .abbreviated, time: .shortened))",
        ]
        var status = SecItemUpdate(baseQuery(r.id) as CFDictionary, attrs as CFDictionary)
        if status == errSecItemNotFound {
            var add = baseQuery(r.id).merging(attrs) { $1 }
            // Itens sincronizados não podem ser "só este aparelho"; liberados depois do 1º desbloqueio
            // para a viagem poder ser gravada com a tela bloqueada.
            add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
            status = SecItemAdd(add as CFDictionary, nil)
        }
        guard status == errSecSuccess else { throw StoreError.keychain(status) }
    }

    static func all() throws -> [TripRecord] {
        var q = baseQuery()
        q[kSecMatchLimit as String] = kSecMatchLimitAll
        q[kSecReturnData as String] = true
        var out: CFTypeRef?
        let status = SecItemCopyMatching(q as CFDictionary, &out)
        if status == errSecItemNotFound { return [] }
        guard status == errSecSuccess else { throw StoreError.keychain(status) }
        let items = out as? [Data] ?? []
        return items.compactMap { try? JSONDecoder().decode(TripRecord.self, from: $0) }
            .sorted { $0.startedAt > $1.startedAt }
    }

    static func delete(_ id: UUID) throws {
        let status = SecItemDelete(baseQuery(id) as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else { throw StoreError.keychain(status) }
    }
}
