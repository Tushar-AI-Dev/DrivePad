import Foundation
import DrivePadProtocol

/// Live snapshot of the latest validated controller state on macOS.
public struct ControllerState: Sendable, Equatable {
    public var buttons: UInt32
    public var dpadHat: UInt8
    public var leftStickX: Float
    public var leftStickY: Float
    public var rightStickX: Float
    public var rightStickY: Float
    public var steering: Float
    public var accelerator: Float
    public var brake: Float
    public var leftTrigger: Float
    public var rightTrigger: Float
    public var flags: PacketFlags
    public var sequence: UInt32
    public var timestampMicros: UInt64
    public var isNeutralized: Bool

    public init(
        buttons: UInt32 = 0,
        dpadHat: UInt8 = DrivePadProtocolConstants.dpadCentered,
        leftStickX: Float = 0,
        leftStickY: Float = 0,
        rightStickX: Float = 0,
        rightStickY: Float = 0,
        steering: Float = 0,
        accelerator: Float = 0,
        brake: Float = 0,
        leftTrigger: Float = 0,
        rightTrigger: Float = 0,
        flags: PacketFlags = [.neutralReset],
        sequence: UInt32 = 0,
        timestampMicros: UInt64 = 0,
        isNeutralized: Bool = true
    ) {
        self.buttons = buttons
        self.dpadHat = dpadHat
        self.leftStickX = leftStickX
        self.leftStickY = leftStickY
        self.rightStickX = rightStickX
        self.rightStickY = rightStickY
        self.steering = steering
        self.accelerator = accelerator
        self.brake = brake
        self.leftTrigger = leftTrigger
        self.rightTrigger = rightTrigger
        self.flags = flags
        self.sequence = sequence
        self.timestampMicros = timestampMicros
        self.isNeutralized = isNeutralized
    }

    public static let neutral = ControllerState()

    public init(packet: DrivePadInputPacket) {
        self.buttons = packet.buttons
        self.dpadHat = packet.dpadHat
        self.leftStickX = packet.leftStickX
        self.leftStickY = packet.leftStickY
        self.rightStickX = packet.rightStickX
        self.rightStickY = packet.rightStickY
        self.steering = packet.steering
        self.accelerator = packet.accelerator
        self.brake = packet.brake
        self.leftTrigger = packet.leftTrigger
        self.rightTrigger = packet.rightTrigger
        self.flags = packet.flags
        self.sequence = packet.sequence
        self.timestampMicros = packet.timestampMicros
        self.isNeutralized = packet.flags.contains(.neutralReset)
    }

    public func isPressed(_ button: DrivePadButton) -> Bool {
        (buttons & button.bitMask) != 0
    }

    public var activeButtons: [DrivePadButton] {
        DrivePadButton.allCases.filter { isPressed($0) }
    }

    public func axisValue(_ axis: DrivePadAxis) -> Float {
        switch axis {
        case .steering: return steering
        case .leftStickX: return leftStickX
        case .leftStickY: return leftStickY
        case .rightStickX: return rightStickX
        case .rightStickY: return rightStickY
        case .accelerator: return accelerator
        case .brake: return brake
        case .leftTrigger: return leftTrigger
        case .rightTrigger: return rightTrigger
        }
    }
}
