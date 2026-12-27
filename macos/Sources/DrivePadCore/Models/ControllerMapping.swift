import Foundation
import DrivePadProtocol

public enum HIDTargetAxis: String, CaseIterable, Codable, Sendable, Identifiable {
    case x
    case y
    case z
    case rx
    case ry
    case rz
    case slider
    case dial

    public var id: String { rawValue }
    public var displayName: String { rawValue.uppercased() }
}

public struct AxisMappingRule: Codable, Sendable, Equatable {
    public var source: DrivePadAxis
    public var targetHidAxis: HIDTargetAxis
    public var inverted: Bool
    public var deadZone: Float
    public var sensitivity: Float

    public init(
        source: DrivePadAxis,
        targetHidAxis: HIDTargetAxis,
        inverted: Bool = false,
        deadZone: Float = 0.02,
        sensitivity: Float = 1.0
    ) {
        self.source = source
        self.targetHidAxis = targetHidAxis
        self.inverted = inverted
        self.deadZone = deadZone
        self.sensitivity = sensitivity
    }
}

public struct ButtonMappingRule: Codable, Sendable, Equatable {
    public var source: DrivePadButton
    public var hidButtonIndex: Int // 1...32
    public var cgKeyCode: UInt16?
    public var keyLabel: String

    public init(
        source: DrivePadButton,
        hidButtonIndex: Int,
        cgKeyCode: UInt16? = nil,
        keyLabel: String = ""
    ) {
        self.source = source
        self.hidButtonIndex = hidButtonIndex
        self.cgKeyCode = cgKeyCode
        self.keyLabel = keyLabel
    }
}

public struct ControllerMappingProfile: Identifiable, Codable, Sendable, Equatable {
    public var id: String
    public var name: String
    public var description: String
    public var axisRules: [AxisMappingRule]
    public var buttonRules: [ButtonMappingRule]
    public var cgEventSteerLeftKeyCode: UInt16
    public var cgEventSteerRightKeyCode: UInt16
    public var cgEventThrottleKeyCode: UInt16
    public var cgEventBrakeKeyCode: UInt16
    public var cgEventMouseSteeringEnabled: Bool
    public var cgEventMouseSteeringSensitivity: Float
    public var cgEventMouseHalfLockPixels: Int
    public var cgEventRightStickMouseLookEnabled: Bool
    public var cgEventRightStickMouseSensitivity: Float
    public var cgEventTriggersAsMouseClicks: Bool
    public var cgEventAnalogPwmSteering: Bool

    public init(
        id: String,
        name: String,
        description: String,
        axisRules: [AxisMappingRule],
        buttonRules: [ButtonMappingRule],
        cgEventSteerLeftKeyCode: UInt16 = 0,   // A
        cgEventSteerRightKeyCode: UInt16 = 2,  // D
        cgEventThrottleKeyCode: UInt16 = 13,   // W
        cgEventBrakeKeyCode: UInt16 = 1,       // S
        cgEventMouseSteeringEnabled: Bool = false,
        cgEventMouseSteeringSensitivity: Float = 10.0,
        cgEventMouseHalfLockPixels: Int = 180,
        cgEventRightStickMouseLookEnabled: Bool = true,
        cgEventRightStickMouseSensitivity: Float = 10.0,
        cgEventTriggersAsMouseClicks: Bool = true,
        cgEventAnalogPwmSteering: Bool = false
    ) {
        self.id = id
        self.name = name
        self.description = description
        self.axisRules = axisRules
        self.buttonRules = buttonRules
        self.cgEventSteerLeftKeyCode = cgEventSteerLeftKeyCode
        self.cgEventSteerRightKeyCode = cgEventSteerRightKeyCode
        self.cgEventThrottleKeyCode = cgEventThrottleKeyCode
        self.cgEventBrakeKeyCode = cgEventBrakeKeyCode
        self.cgEventMouseSteeringEnabled = cgEventMouseSteeringEnabled
        self.cgEventMouseSteeringSensitivity = cgEventMouseSteeringSensitivity
        self.cgEventMouseHalfLockPixels = cgEventMouseHalfLockPixels
        self.cgEventRightStickMouseLookEnabled = cgEventRightStickMouseLookEnabled
        self.cgEventRightStickMouseSensitivity = cgEventRightStickMouseSensitivity
        self.cgEventTriggersAsMouseClicks = cgEventTriggersAsMouseClicks
        self.cgEventAnalogPwmSteering = cgEventAnalogPwmSteering
    }

    enum CodingKeys: String, CodingKey {
        case id, name, description, axisRules, buttonRules
        case cgEventSteerLeftKeyCode, cgEventSteerRightKeyCode, cgEventThrottleKeyCode, cgEventBrakeKeyCode
        case cgEventMouseSteeringEnabled, cgEventMouseSteeringSensitivity, cgEventMouseHalfLockPixels
        case cgEventRightStickMouseLookEnabled, cgEventRightStickMouseSensitivity, cgEventTriggersAsMouseClicks, cgEventAnalogPwmSteering
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decode(String.self, forKey: .name)
        description = try c.decode(String.self, forKey: .description)
        axisRules = try c.decode([AxisMappingRule].self, forKey: .axisRules)
        buttonRules = try c.decode([ButtonMappingRule].self, forKey: .buttonRules)
        cgEventSteerLeftKeyCode = try c.decodeIfPresent(UInt16.self, forKey: .cgEventSteerLeftKeyCode) ?? 0
        cgEventSteerRightKeyCode = try c.decodeIfPresent(UInt16.self, forKey: .cgEventSteerRightKeyCode) ?? 2
        cgEventThrottleKeyCode = try c.decodeIfPresent(UInt16.self, forKey: .cgEventThrottleKeyCode) ?? 13
        cgEventBrakeKeyCode = try c.decodeIfPresent(UInt16.self, forKey: .cgEventBrakeKeyCode) ?? 1
        cgEventMouseSteeringEnabled = try c.decodeIfPresent(Bool.self, forKey: .cgEventMouseSteeringEnabled) ?? false
        cgEventMouseSteeringSensitivity = try c.decodeIfPresent(Float.self, forKey: .cgEventMouseSteeringSensitivity) ?? 10.0
        cgEventMouseHalfLockPixels = try c.decodeIfPresent(Int.self, forKey: .cgEventMouseHalfLockPixels) ?? 180
        cgEventRightStickMouseLookEnabled = try c.decodeIfPresent(Bool.self, forKey: .cgEventRightStickMouseLookEnabled) ?? true
        cgEventRightStickMouseSensitivity = try c.decodeIfPresent(Float.self, forKey: .cgEventRightStickMouseSensitivity) ?? 10.0
        cgEventTriggersAsMouseClicks = try c.decodeIfPresent(Bool.self, forKey: .cgEventTriggersAsMouseClicks) ?? true
        cgEventAnalogPwmSteering = try c.decodeIfPresent(Bool.self, forKey: .cgEventAnalogPwmSteering) ?? false
    }

    public static let ets2Default = ControllerMappingProfile(
        id: "ets2_default",
        name: "ETS2 Truck Simulator",
        description: "Maps continuous steering, throttle, brake pedals, and truck cockpit controls.",
        axisRules: [
            AxisMappingRule(source: .steering, targetHidAxis: .x),
            AxisMappingRule(source: .leftStickY, targetHidAxis: .y),
            AxisMappingRule(source: .rightStickX, targetHidAxis: .rx),
            AxisMappingRule(source: .rightStickY, targetHidAxis: .ry),
            AxisMappingRule(source: .accelerator, targetHidAxis: .rz),
            AxisMappingRule(source: .brake, targetHidAxis: .z),
            AxisMappingRule(source: .leftTrigger, targetHidAxis: .slider),
            AxisMappingRule(source: .rightTrigger, targetHidAxis: .dial)
        ],
        buttonRules: [
            ButtonMappingRule(source: .a, hidButtonIndex: 1, cgKeyCode: 36, keyLabel: "Return"),
            ButtonMappingRule(source: .b, hidButtonIndex: 2, cgKeyCode: 53, keyLabel: "Escape"),
            ButtonMappingRule(source: .x, hidButtonIndex: 3, cgKeyCode: 14, keyLabel: "E"),
            ButtonMappingRule(source: .y, hidButtonIndex: 4, cgKeyCode: 49, keyLabel: "Space"),
            ButtonMappingRule(source: .lb, hidButtonIndex: 5, cgKeyCode: 56, keyLabel: "LShift (Gear-)"),
            ButtonMappingRule(source: .rb, hidButtonIndex: 6, cgKeyCode: 59, keyLabel: "LCtrl (Gear+)"),
            ButtonMappingRule(source: .back, hidButtonIndex: 7, cgKeyCode: 46, keyLabel: "M (Map)"),
            ButtonMappingRule(source: .start, hidButtonIndex: 8, cgKeyCode: 53, keyLabel: "Esc"),
            ButtonMappingRule(source: .guide, hidButtonIndex: 9, cgKeyCode: 18, keyLabel: "1"),
            ButtonMappingRule(source: .l3, hidButtonIndex: 10, cgKeyCode: nil, keyLabel: "None"),
            ButtonMappingRule(source: .r3, hidButtonIndex: 11, cgKeyCode: nil, keyLabel: "None"),
            ButtonMappingRule(source: .engineStartStop, hidButtonIndex: 12, cgKeyCode: 14, keyLabel: "E (Engine)"),
            ButtonMappingRule(source: .indicatorLeft, hidButtonIndex: 13, cgKeyCode: 33, keyLabel: "[ (Left Blinker)"),
            ButtonMappingRule(source: .indicatorRight, hidButtonIndex: 14, cgKeyCode: 30, keyLabel: "] (Right Blinker)"),
            ButtonMappingRule(source: .hazardLights, hidButtonIndex: 15, cgKeyCode: 3, keyLabel: "F (Hazard)"),
            ButtonMappingRule(source: .headlights, hidButtonIndex: 16, cgKeyCode: 37, keyLabel: "L (Lights)"),
            ButtonMappingRule(source: .horn, hidButtonIndex: 17, cgKeyCode: 4, keyLabel: "H (Horn)"),
            ButtonMappingRule(source: .wipers, hidButtonIndex: 18, cgKeyCode: 35, keyLabel: "P (Wipers)"),
            ButtonMappingRule(source: .cruiseControl, hidButtonIndex: 19, cgKeyCode: 8, keyLabel: "C (Cruise)"),
            ButtonMappingRule(source: .cameraCycle, hidButtonIndex: 20, cgKeyCode: 18, keyLabel: "1 (Camera)"),
            ButtonMappingRule(source: .parkingBrake, hidButtonIndex: 21, cgKeyCode: 49, keyLabel: "Space (Park)"),
            ButtonMappingRule(source: .handbrake, hidButtonIndex: 22, cgKeyCode: 11, keyLabel: "B (Brake)"),
            ButtonMappingRule(source: .engineBrake, hidButtonIndex: 23, cgKeyCode: 11, keyLabel: "B (Eng Brake)"),
            ButtonMappingRule(source: .retarderUp, hidButtonIndex: 24, cgKeyCode: 42, keyLabel: "' (Retarder+)"),
            ButtonMappingRule(source: .retarderDown, hidButtonIndex: 25, cgKeyCode: 41, keyLabel: "; (Retarder-)"),
            ButtonMappingRule(source: .lookLeft, hidButtonIndex: 26, cgKeyCode: 21, keyLabel: "4 (Look L)"),
            ButtonMappingRule(source: .lookRight, hidButtonIndex: 27, cgKeyCode: 22, keyLabel: "6 (Look R)"),
            ButtonMappingRule(source: .dashboardNav, hidButtonIndex: 28, cgKeyCode: 34, keyLabel: "I (Dashboard)"),
            ButtonMappingRule(source: .vehicleReset, hidButtonIndex: 29, cgKeyCode: 99, keyLabel: "F3 (Reset)"),
            ButtonMappingRule(source: .custom1, hidButtonIndex: 30, cgKeyCode: 17, keyLabel: "T (Trailer)"),
            ButtonMappingRule(source: .custom2, hidButtonIndex: 31, cgKeyCode: 31, keyLabel: "O (Beacon)"),
            ButtonMappingRule(source: .custom3, hidButtonIndex: 32, cgKeyCode: 9, keyLabel: "V (Diff Lock)")
        ]
    )

    public static let forzaDefault = ControllerMappingProfile(
        id: "forza_default",
        name: "Forza Horizon / Motorsport",
        description: "Tuned for Forza racing: smooth progressive steering, throttle/brake, handbrake, shift +/-, clutch, rewind, photo & telemetry.",
        axisRules: [
            AxisMappingRule(source: .steering, targetHidAxis: .x, deadZone: 0.01, sensitivity: 1.05),
            AxisMappingRule(source: .leftStickY, targetHidAxis: .y),
            AxisMappingRule(source: .rightStickX, targetHidAxis: .rx),
            AxisMappingRule(source: .rightStickY, targetHidAxis: .ry),
            AxisMappingRule(source: .accelerator, targetHidAxis: .rz, deadZone: 0.01, sensitivity: 1.05),
            AxisMappingRule(source: .brake, targetHidAxis: .z, deadZone: 0.01, sensitivity: 1.05),
            AxisMappingRule(source: .leftTrigger, targetHidAxis: .slider),
            AxisMappingRule(source: .rightTrigger, targetHidAxis: .dial)
        ],
        buttonRules: [
            ButtonMappingRule(source: .a, hidButtonIndex: 1, cgKeyCode: 49, keyLabel: "Space (Handbrake)"),
            ButtonMappingRule(source: .b, hidButtonIndex: 2, cgKeyCode: 14, keyLabel: "E (Shift +)"),
            ButtonMappingRule(source: .x, hidButtonIndex: 3, cgKeyCode: 12, keyLabel: "Q (Shift -)"),
            ButtonMappingRule(source: .y, hidButtonIndex: 4, cgKeyCode: 15, keyLabel: "R (Rewind)"),
            ButtonMappingRule(source: .lb, hidButtonIndex: 5, cgKeyCode: 56, keyLabel: "LShift (Clutch)"),
            ButtonMappingRule(source: .rb, hidButtonIndex: 6, cgKeyCode: 8, keyLabel: "C (Camera)"),
            ButtonMappingRule(source: .back, hidButtonIndex: 7, cgKeyCode: 46, keyLabel: "M (Map)"),
            ButtonMappingRule(source: .start, hidButtonIndex: 8, cgKeyCode: 53, keyLabel: "Esc (Pause)"),
            ButtonMappingRule(source: .guide, hidButtonIndex: 9, cgKeyCode: 48, keyLabel: "Tab"),
            ButtonMappingRule(source: .l3, hidButtonIndex: 10, cgKeyCode: nil, keyLabel: "None"),
            ButtonMappingRule(source: .r3, hidButtonIndex: 11, cgKeyCode: 4, keyLabel: "H (Horn)"),
            ButtonMappingRule(source: .engineStartStop, hidButtonIndex: 12, cgKeyCode: 14, keyLabel: "E"),
            ButtonMappingRule(source: .indicatorLeft, hidButtonIndex: 13, cgKeyCode: 33, keyLabel: "["),
            ButtonMappingRule(source: .indicatorRight, hidButtonIndex: 14, cgKeyCode: 30, keyLabel: "]"),
            ButtonMappingRule(source: .hazardLights, hidButtonIndex: 15, cgKeyCode: 3, keyLabel: "F"),
            ButtonMappingRule(source: .headlights, hidButtonIndex: 16, cgKeyCode: 37, keyLabel: "L (Lights)"),
            ButtonMappingRule(source: .horn, hidButtonIndex: 17, cgKeyCode: 4, keyLabel: "H (Horn)"),
            ButtonMappingRule(source: .wipers, hidButtonIndex: 18, cgKeyCode: 35, keyLabel: "P"),
            ButtonMappingRule(source: .cruiseControl, hidButtonIndex: 19, cgKeyCode: 8, keyLabel: "C"),
            ButtonMappingRule(source: .cameraCycle, hidButtonIndex: 20, cgKeyCode: 8, keyLabel: "C (Camera)"),
            ButtonMappingRule(source: .parkingBrake, hidButtonIndex: 21, cgKeyCode: 49, keyLabel: "Space"),
            ButtonMappingRule(source: .handbrake, hidButtonIndex: 22, cgKeyCode: 49, keyLabel: "Space (Handbrake)"),
            ButtonMappingRule(source: .engineBrake, hidButtonIndex: 23, cgKeyCode: 12, keyLabel: "Q"),
            ButtonMappingRule(source: .retarderUp, hidButtonIndex: 24, cgKeyCode: 14, keyLabel: "E"),
            ButtonMappingRule(source: .retarderDown, hidButtonIndex: 25, cgKeyCode: 12, keyLabel: "Q"),
            ButtonMappingRule(source: .lookLeft, hidButtonIndex: 26, cgKeyCode: 123, keyLabel: "Left Arrow"),
            ButtonMappingRule(source: .lookRight, hidButtonIndex: 27, cgKeyCode: 124, keyLabel: "Right Arrow"),
            ButtonMappingRule(source: .dashboardNav, hidButtonIndex: 28, cgKeyCode: 17, keyLabel: "T (Telemetry)"),
            ButtonMappingRule(source: .vehicleReset, hidButtonIndex: 29, cgKeyCode: 15, keyLabel: "R (Rewind)"),
            ButtonMappingRule(source: .custom1, hidButtonIndex: 30, cgKeyCode: 3, keyLabel: "F (Look Back)"),
            ButtonMappingRule(source: .custom2, hidButtonIndex: 31, cgKeyCode: 35, keyLabel: "P (Photo Mode)"),
            ButtonMappingRule(source: .custom3, hidButtonIndex: 32, cgKeyCode: nil, keyLabel: "Custom 3")
        ],
        cgEventTriggersAsMouseClicks: false,
        cgEventAnalogPwmSteering: true
    )

    public static let touchpadMouse = ControllerMappingProfile(
        id: "touchpad_mouse",
        name: "Laptop Touchpad & Mouse",
        description: "Controls macOS cursor directly from DrivePad Touchpad with tap/right-click & navigation keys.",
        axisRules: [
            AxisMappingRule(source: .rightStickX, targetHidAxis: .rx, deadZone: 0.008, sensitivity: 1.0),
            AxisMappingRule(source: .rightStickY, targetHidAxis: .ry, deadZone: 0.008, sensitivity: 1.0),
            AxisMappingRule(source: .leftTrigger, targetHidAxis: .z),
            AxisMappingRule(source: .rightTrigger, targetHidAxis: .rz)
        ],
        buttonRules: ets2Default.buttonRules,
        cgEventRightStickMouseLookEnabled: true,
        cgEventRightStickMouseSensitivity: 14.0,
        cgEventTriggersAsMouseClicks: true,
        cgEventAnalogPwmSteering: false
    )

    public static let standardGamepad = ControllerMappingProfile(
        id: "standard_gamepad",
        name: "Standard Universal Gamepad",
        description: "Standard dual-stick Xbox/PlayStation compatible axis & button layout.",
        axisRules: [
            AxisMappingRule(source: .leftStickX, targetHidAxis: .x),
            AxisMappingRule(source: .leftStickY, targetHidAxis: .y),
            AxisMappingRule(source: .rightStickX, targetHidAxis: .rx),
            AxisMappingRule(source: .rightStickY, targetHidAxis: .ry),
            AxisMappingRule(source: .leftTrigger, targetHidAxis: .z),
            AxisMappingRule(source: .rightTrigger, targetHidAxis: .rz)
        ],
        buttonRules: ets2Default.buttonRules
    )
}
