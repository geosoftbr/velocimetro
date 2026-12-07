import CoreMotion
import Foundation
import UIKit

/// Sensores do aparelho para o "painel para nerds". Só liga enquanto o painel está aberto.
@MainActor
final class Telemetry: ObservableObject {
    struct G { var x = 0.0, y = 0.0, z = 0.0 }

    // Força G (aceleração sem a gravidade, em g)
    @Published private(set) var gTotal = 0.0
    @Published private(set) var gHorizontal = 0.0
    @Published private(set) var gVertical = 0.0
    @Published private(set) var gPeak = 0.0
    @Published private(set) var gDevice = G()
    // Barômetro
    @Published private(set) var pressureKPa: Double?
    @Published private(set) var relativeAltitude: Double?
    @Published private(set) var absoluteAltitude: Double?
    @Published private(set) var absoluteAccuracy: Double?
    @Published private(set) var altimeterError: String?
    // Aparelho
    @Published private(set) var thermal: ProcessInfo.ThermalState = ProcessInfo.processInfo.thermalState
    @Published private(set) var battery: Float = -1
    @Published private(set) var batteryState: UIDevice.BatteryState = .unknown
    @Published private(set) var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled

    private let motion = CMMotionManager()
    private let altimeter = CMAltimeter()
    private var timer: Timer?
    private var running = false

    var hasAccelerometer: Bool { motion.isAccelerometerAvailable }
    var hasGyro: Bool { motion.isGyroAvailable }
    var hasMagnetometer: Bool { motion.isMagnetometerAvailable }
    var hasDeviceMotion: Bool { motion.isDeviceMotionAvailable }
    var hasBarometer: Bool { CMAltimeter.isRelativeAltitudeAvailable() }
    var hasAbsoluteAltitude: Bool { CMAltimeter.isAbsoluteAltitudeAvailable() }

    func start() {
        guard !running else { return }
        running = true

        if motion.isDeviceMotionAvailable {
            motion.deviceMotionUpdateInterval = 1.0 / 30
            motion.startDeviceMotionUpdates(to: .main) { [weak self] m, _ in
                guard let m else { return }
                MainActor.assumeIsolated { self?.handle(m) }
            }
        }

        if hasBarometer {
            altimeter.startRelativeAltitudeUpdates(to: .main) { [weak self] d, err in
                MainActor.assumeIsolated {
                    if let err { self?.altimeterError = Self.describe(err); return }
                    guard let d else { return }
                    self?.pressureKPa = d.pressure.doubleValue
                    self?.relativeAltitude = d.relativeAltitude.doubleValue
                }
            }
        }
        if hasAbsoluteAltitude {
            altimeter.startAbsoluteAltitudeUpdates(to: .main) { [weak self] d, err in
                MainActor.assumeIsolated {
                    if let err { self?.altimeterError = Self.describe(err); return }
                    guard let d else { return }
                    self?.absoluteAltitude = d.altitude
                    self?.absoluteAccuracy = d.accuracy
                }
            }
        }

        UIDevice.current.isBatteryMonitoringEnabled = true
        readDevice()
        timer = Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.readDevice() }
        }
    }

    func stop() {
        guard running else { return }
        running = false
        motion.stopDeviceMotionUpdates()
        altimeter.stopRelativeAltitudeUpdates()
        altimeter.stopAbsoluteAltitudeUpdates()
        timer?.invalidate()
        timer = nil
        UIDevice.current.isBatteryMonitoringEnabled = false
    }

    func resetPeak() { gPeak = 0 }

    private func handle(_ m: CMDeviceMotion) {
        let a = m.userAcceleration, g = m.gravity   // ambos em g, no referencial do aparelho
        let total = (a.x * a.x + a.y * a.y + a.z * a.z).squareRoot()
        // Separa a aceleração em vertical (na direção da gravidade) e horizontal (frenagem, arrancada, curva),
        // o que funciona em qualquer posição do iPhone no suporte.
        let gn = max(1e-6, (g.x * g.x + g.y * g.y + g.z * g.z).squareRoot())
        let vert = (a.x * g.x + a.y * g.y + a.z * g.z) / gn
        let horiz = max(0, total * total - vert * vert).squareRoot()
        // suavização leve para a leitura não tremer
        gTotal = gTotal * 0.7 + total * 0.3
        gVertical = gVertical * 0.7 + (-vert) * 0.3
        gHorizontal = gHorizontal * 0.7 + horiz * 0.3
        gDevice = G(x: a.x, y: a.y, z: a.z)
        if gHorizontal > gPeak { gPeak = gHorizontal }
    }

    private func readDevice() {
        thermal = ProcessInfo.processInfo.thermalState
        battery = UIDevice.current.batteryLevel
        batteryState = UIDevice.current.batteryState
        lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    }

    private static func describe(_ err: Error) -> String {
        if (err as NSError).code == Int(CMErrorMotionActivityNotAuthorized.rawValue) {
            return "Sem permissão de Movimento e Preparo Físico"
        }
        return err.localizedDescription
    }
}
