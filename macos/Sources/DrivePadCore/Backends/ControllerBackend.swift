import Foundation
import DrivePadProtocol

public enum BackendStatus: Sendable, Equatable {
    case disconnected
    case initializing
    case active(detail: String)
    case unavailable(reason: String, remediation: String)
    case error(String)

    public var isReady: Bool {
        if case .active = self { return true }
        return false
    }

    public var shortLabel: String {
        switch self {
        case .disconnected: return "Disconnected"
        case .initializing: return "Initializing"
        case .active: return "Active"
        case .unavailable: return "Unavailable"
        case .error: return "Error"
        }
    }
}

public struct BackendCapability: Sendable, Equatable {
    public let supportsAnalogAxes: Bool
    public let exposesSystemGamepad: Bool
    public let requiresEntitlement: String?
    public let requiresAccessibility: Bool

    public init(
        supportsAnalogAxes: Bool,
        exposesSystemGamepad: Bool,
        requiresEntitlement: String? = nil,
        requiresAccessibility: Bool = false
    ) {
        self.supportsAnalogAxes = supportsAnalogAxes
        self.exposesSystemGamepad = exposesSystemGamepad
        self.requiresEntitlement = requiresEntitlement
        self.requiresAccessibility = requiresAccessibility
    }
}

/// Modular controller output backend interface. Network receivers remain decoupled from output drivers.
public protocol ControllerBackend: AnyObject, Sendable {
    var id: String { get }
    var displayName: String { get }
    var summary: String { get }
    var capabilities: BackendCapability { get }

    func connect() async
    func disconnect() async
    func setButton(_ button: DrivePadButton, pressed: Bool)
    func setAxis(_ axis: DrivePadAxis, value: Float)
    func updateState(_ state: ControllerState, mapping: ControllerMappingProfile)
    func getStatus() -> BackendStatus
}
