import Foundation

/// Constants and button bitmask definitions shared between Android and macOS.
public enum DrivePadProtocolConstants {
    public static let magicByte0: UInt8 = 0x44 // 'D'
    public static let magicByte1: UInt8 = 0x50 // 'P'
    public static let protocolVersion: UInt8 = 1
    public static let packetSize: Int = 48
    public static let defaultUdpPort: UInt16 = 47800
    public static let defaultDiscoveryPort: UInt16 = 47801
    public static let defaultTcpPort: UInt16 = 47802
    public static let bonjourServiceType: String = "_drivepad._tcp"
    public static let dpadCentered: UInt8 = 0x0F
}

public struct PacketFlags: OptionSet, Sendable, Hashable {
    public let rawValue: UInt8
    public init(rawValue: UInt8) { self.rawValue = rawValue }

    public static let neutralReset   = PacketFlags(rawValue: 1 << 0)
    public static let steeringActive = PacketFlags(rawValue: 1 << 1)
    public static let gyroActive     = PacketFlags(rawValue: 1 << 2)
    public static let heartbeat      = PacketFlags(rawValue: 1 << 3)
    public static let touchpadActive = PacketFlags(rawValue: 1 << 4)
}

/// Logical digital button identifiers matching bit indices 0..31 in the 48-byte packet.
public enum DrivePadButton: Int, CaseIterable, Codable, Sendable, Identifiable {
    case a = 0
    case b = 1
    case x = 2
    case y = 3
    case lb = 4
    case rb = 5
    case back = 6
    case start = 7
    case guide = 8
    case l3 = 9
    case r3 = 10
    case engineStartStop = 11
    case indicatorLeft = 12
    case indicatorRight = 13
    case hazardLights = 14
    case headlights = 15
    case horn = 16
    case wipers = 17
    case cruiseControl = 18
    case cameraCycle = 19
    case parkingBrake = 20
    case handbrake = 21
    case engineBrake = 22
    case retarderUp = 23
    case retarderDown = 24
    case lookLeft = 25
    case lookRight = 26
    case dashboardNav = 27
    case vehicleReset = 28
    case custom1 = 29
    case custom2 = 30
    case custom3 = 31

    public var id: Int { rawValue }

    public var bitMask: UInt32 { UInt32(1) << rawValue }

    public var displayName: String {
        switch self {
        case .a: return "A / Cross"
        case .b: return "B / Circle"
        case .x: return "X / Square"
        case .y: return "Y / Triangle"
        case .lb: return "LB / Gear Down"
        case .rb: return "RB / Gear Up"
        case .back: return "Back / View"
        case .start: return "Start / Menu"
        case .guide: return "Guide"
        case .l3: return "L3"
        case .r3: return "R3"
        case .engineStartStop: return "Engine Start/Stop"
        case .indicatorLeft: return "Left Indicator"
        case .indicatorRight: return "Right Indicator"
        case .hazardLights: return "Hazard Lights"
        case .headlights: return "Headlights"
        case .horn: return "Horn"
        case .wipers: return "Wipers"
        case .cruiseControl: return "Cruise Control"
        case .cameraCycle: return "Camera"
        case .parkingBrake: return "Parking Brake"
        case .handbrake: return "Handbrake"
        case .engineBrake: return "Engine Brake"
        case .retarderUp: return "Retarder +"
        case .retarderDown: return "Retarder -"
        case .lookLeft: return "Look Left"
        case .lookRight: return "Look Right"
        case .dashboardNav: return "Dashboard Nav"
        case .vehicleReset: return "Vehicle Reset"
        case .custom1: return "Custom 1"
        case .custom2: return "Custom 2"
        case .custom3: return "Custom 3"
        }
    }
}

public enum DrivePadAxis: String, CaseIterable, Codable, Sendable, Identifiable {
    case steering
    case leftStickX
    case leftStickY
    case rightStickX
    case rightStickY
    case accelerator
    case brake
    case leftTrigger
    case rightTrigger

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .steering: return "Steering Wheel"
        case .leftStickX: return "Left Stick X"
        case .leftStickY: return "Left Stick Y"
        case .rightStickX: return "Right Stick X"
        case .rightStickY: return "Right Stick Y"
        case .accelerator: return "Accelerator Pedal"
        case .brake: return "Brake Pedal"
        case .leftTrigger: return "Left Trigger (LT)"
        case .rightTrigger: return "Right Trigger (RT)"
        }
    }

    public var isSigned: Bool {
        switch self {
        case .steering, .leftStickX, .leftStickY, .rightStickX, .rightStickY:
            return true
        case .accelerator, .brake, .leftTrigger, .rightTrigger:
            return false
        }
    }
}
