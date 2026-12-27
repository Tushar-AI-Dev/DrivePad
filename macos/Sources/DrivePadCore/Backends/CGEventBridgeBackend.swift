import Foundation
import CoreGraphics
import ApplicationServices
import os
import DrivePadProtocol

/// Real macOS CGEvent keyboard & mouse output bridge.
/// Works without paid Apple entitlements (requires macOS Accessibility permission) and translates:
/// - Mapped buttons -> keyboard keys
/// - Left Stick X/Y & D-Pad -> WASD / Arrow keys
/// - Right Stick X/Y -> smooth Mouse Look
/// - LT / RT Triggers -> Right / Left Mouse Clicks
/// - Steering & Pedals -> Exact pixel-tracked Mouse Steering or A/D/W/S keys
public final class CGEventBridgeBackend: ControllerBackend, @unchecked Sendable {
    public let id = "cgevent_bridge"
    public let displayName = "CGEvent Keyboard & Mouse Bridge"
    public let summary = "Translates sticks, steering, pedals, D-pad, triggers, and buttons into macOS keyboard & mouse game events."
    public let capabilities = BackendCapability(
        supportsAnalogAxes: false,
        exposesSystemGamepad: false,
        requiresEntitlement: nil,
        requiresAccessibility: true
    )

    private let lock = OSAllocatedUnfairLock(initialState: InternalState())
    private let tickQueue = DispatchQueue(label: "com.drivepad.cgevent-tick", qos: .userInteractive)
    private var eventSource: CGEventSource?
    private var tickTimer: DispatchSourceTimer?

    private struct InternalState {
        var status: BackendStatus = .disconnected
        var currentState: ControllerState = .neutral
        var currentMapping: ControllerMappingProfile = .ets2Default
        var heldKeys: Set<UInt16> = []
        var leftMouseDown: Bool = false
        var rightMouseDown: Bool = false
        var pwmPhase: Int = 0
        /// Exact integer pixel offset emitted so far for mouse steering (guarantees zero drift on return to center).
        var emittedMouseSteerPixels: Int = 0
        var mouseLookAccumX: Float = 0
        var mouseLookAccumY: Float = 0
        var lastLeftClickAt: ContinuousClock.Instant? = nil
        var leftClickCount: Int64 = 1
    }

    public init() {}

    public static func isAccessibilityTrusted(prompt: Bool = false) -> Bool {
        if prompt {
            let options = ["AXTrustedCheckOptionPrompt": true] as CFDictionary
            return AXIsProcessTrustedWithOptions(options)
        }
        return AXIsProcessTrusted()
    }

    public func connect() async {
        guard Self.isAccessibilityTrusted(prompt: false) else {
            lock.withLock {
                $0.status = .unavailable(
                    reason: "macOS Accessibility permission is required to send keyboard/mouse events to games.",
                    remediation: "Click 'Grant Accessibility' and enable DrivePad Companion in System Settings -> Privacy & Security -> Accessibility."
                )
            }
            return
        }

        eventSource = CGEventSource(stateID: .hidSystemState)
        lock.withLock {
            $0.heldKeys.removeAll()
            $0.leftMouseDown = false
            $0.rightMouseDown = false
            $0.pwmPhase = 0
            $0.emittedMouseSteerPixels = 0
            $0.mouseLookAccumX = 0
            $0.mouseLookAccumY = 0
            $0.status = .active(detail: "CGEvent Keyboard & Mouse Bridge active (Accessibility granted)")
        }
        startTickLoop()
    }

    public func disconnect() async {
        tickTimer?.cancel()
        tickTimer = nil
        releaseAllInputs()
        eventSource = nil
        lock.withLock {
            $0.currentState = .neutral
            $0.emittedMouseSteerPixels = 0
            $0.status = .disconnected
        }
    }

    /// Resets the tracked mouse steering offset without sending corrective mouse movement.
    public func recenterMouseSteeringTracker() {
        lock.withLock { $0.emittedMouseSteerPixels = 0 }
    }

    public func setButton(_ button: DrivePadButton, pressed: Bool) {
        lock.withLock { s in
            if pressed {
                s.currentState.buttons |= button.bitMask
            } else {
                s.currentState.buttons &= ~button.bitMask
            }
        }
    }

    public func setAxis(_ axis: DrivePadAxis, value: Float) {
        lock.withLock { s in
            switch axis {
            case .steering: s.currentState.steering = value
            case .leftStickX: s.currentState.leftStickX = value
            case .leftStickY: s.currentState.leftStickY = value
            case .rightStickX: s.currentState.rightStickX = value
            case .rightStickY: s.currentState.rightStickY = value
            case .accelerator: s.currentState.accelerator = value
            case .brake: s.currentState.brake = value
            case .leftTrigger: s.currentState.leftTrigger = value
            case .rightTrigger: s.currentState.rightTrigger = value
            }
        }
    }

    public func updateState(_ state: ControllerState, mapping: ControllerMappingProfile) {
        lock.withLock { s in
            s.currentState = state
            s.currentMapping = mapping
        }
        // Only flush digital keys immediately on state arrival; mouse steering interpolates smoothly on the 100Hz tick timer.
        if !mapping.cgEventMouseSteeringEnabled {
            processFrameTick(advancePwm: false, emitMouse: false)
        }
    }

    public func getStatus() -> BackendStatus {
        lock.withLock { $0.status }
    }

    private func startTickLoop() {
        tickTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: tickQueue)
        timer.schedule(deadline: .now() + .milliseconds(10), repeating: .milliseconds(10)) // 100 Hz smooth interpolation
        timer.setEventHandler { [weak self] in
            self?.processFrameTick(advancePwm: true, emitMouse: true)
        }
        timer.resume()
        tickTimer = timer
    }

    private func processFrameTick(advancePwm: Bool, emitMouse: Bool) {
        let actions = lock.withLock { s -> (
            isReady: Bool,
            down: [UInt16],
            up: [UInt16],
            mouseDeltaX: Int,
            mouseDeltaY: Int,
            leftMouseChange: Bool?,
            rightMouseChange: Bool?,
            dragLeft: Bool,
            dragRight: Bool,
            leftClickState: Int64
        ) in
            guard s.status.isReady else {
                return (false, [], [], 0, 0, nil, nil, false, false, 1)
            }

            if advancePwm {
                s.pwmPhase = (s.pwmPhase + 1) % 10
            }

            let state = s.currentState
            let mapping = s.currentMapping
            var desiredKeys = Set<UInt16>()
            var wantLeftMouse = false
            var wantRightMouse = false
            var dxInt = 0
            var dyInt = 0

            if !state.isNeutralized {
                for rule in mapping.buttonRules {
                    if state.isPressed(rule.source), let code = rule.cgKeyCode {
                        desiredKeys.insert(code)
                    }
                }

                // D-Pad Hat -> Arrow keys (123=Left, 124=Right, 125=Down, 126=Up)
                switch state.dpadHat {
                case 0: desiredKeys.insert(126)
                case 1: desiredKeys.insert(126); desiredKeys.insert(124)
                case 2: desiredKeys.insert(124)
                case 3: desiredKeys.insert(125); desiredKeys.insert(124)
                case 4: desiredKeys.insert(125)
                case 5: desiredKeys.insert(125); desiredKeys.insert(123)
                case 6: desiredKeys.insert(123)
                case 7: desiredKeys.insert(126); desiredKeys.insert(123)
                default: break
                }

                // Left Stick -> WASD
                if state.leftStickX < -0.25 { desiredKeys.insert(mapping.cgEventSteerLeftKeyCode) }
                if state.leftStickX > 0.25 { desiredKeys.insert(mapping.cgEventSteerRightKeyCode) }
                if state.leftStickY < -0.25 { desiredKeys.insert(mapping.cgEventThrottleKeyCode) }
                if state.leftStickY > 0.25 { desiredKeys.insert(mapping.cgEventBrakeKeyCode) }

                // Pedals -> Throttle / Brake
                if state.accelerator > 0.12 {
                    desiredKeys.insert(mapping.cgEventThrottleKeyCode)
                }
                if state.brake > 0.12 {
                    desiredKeys.insert(mapping.cgEventBrakeKeyCode)
                }

                // Steering -> Exact integer-tracked Mouse Steering or A/D keys
                let steerRuleSens = mapping.axisRules.first(where: { $0.source == .steering })?.sensitivity ?? 1.0
                let effectiveSteer = max(-1.0, min(1.0, state.steering * max(0.2, min(2.5, steerRuleSens))))

                if mapping.cgEventMouseSteeringEnabled {
                    if emitMouse {
                        let halfLockPixels = Double(max(50, min(600, mapping.cgEventMouseHalfLockPixels)))
                        let targetPixels = Int((Double(effectiveSteer) * halfLockPixels).rounded())
                        let diff = targetPixels - s.emittedMouseSteerPixels
                        if diff != 0 {
                            // Rate-limit to max 12 px per 10ms tick so Wine/ETS2 never drops fast turns
                            let step = max(-12, min(12, diff))
                            s.emittedMouseSteerPixels += step
                            dxInt += step
                        }
                    }
                } else {
                    s.emittedMouseSteerPixels = 0
                    if abs(effectiveSteer) > 0.10 {
                        let activeSteps = mapping.cgEventAnalogPwmSteering
                            ? max(1, min(10, Int((abs(effectiveSteer) * 10.0).rounded())))
                            : 10
                        if s.pwmPhase < activeSteps {
                            if effectiveSteer < 0 {
                                desiredKeys.insert(mapping.cgEventSteerLeftKeyCode)
                            } else {
                                desiredKeys.insert(mapping.cgEventSteerRightKeyCode)
                            }
                        }
                    }
                }

                // Right Stick -> Smooth Sub-Pixel Precision Mouse Look & Laptop Touchpad
                let touchpadActive = state.flags.contains(.touchpadActive)
                if emitMouse && (touchpadActive || mapping.cgEventRightStickMouseLookEnabled) {
                    let baseSens = touchpadActive ? max(14.0, mapping.cgEventRightStickMouseSensitivity) : mapping.cgEventRightStickMouseSensitivity
                    let mouseSens = max(2.0, min(25.0, baseSens))
                    s.mouseLookAccumX += Self.computePrecisionMouseDelta(axis: state.rightStickX, deadZone: 0.008, maxPixelsPerTick: mouseSens)
                    s.mouseLookAccumY += Self.computePrecisionMouseDelta(axis: state.rightStickY, deadZone: 0.008, maxPixelsPerTick: mouseSens)
                    let moveX = Int(s.mouseLookAccumX.rounded(.towardZero))
                    let moveY = Int(s.mouseLookAccumY.rounded(.towardZero))
                    s.mouseLookAccumX -= Float(moveX)
                    s.mouseLookAccumY -= Float(moveY)
                    dxInt += moveX
                    dyInt += moveY
                }

                // Triggers -> Right/Left Mouse Clicks
                if touchpadActive || mapping.cgEventTriggersAsMouseClicks {
                    wantRightMouse = state.leftTrigger > 0.35
                    wantLeftMouse = state.rightTrigger > 0.35
                }
            } else if emitMouse && mapping.cgEventMouseSteeringEnabled && s.emittedMouseSteerPixels != 0 {
                let diff = -s.emittedMouseSteerPixels
                let step = max(-12, min(12, diff))
                s.emittedMouseSteerPixels += step
                dxInt += step
            } else {
                s.mouseLookAccumX = 0
                s.mouseLookAccumY = 0
            }

            let toPress = Array(desiredKeys.subtracting(s.heldKeys))
            let toRelease = Array(s.heldKeys.subtracting(desiredKeys))
            s.heldKeys = desiredKeys

            var leftChange: Bool? = nil
            if wantLeftMouse != s.leftMouseDown {
                s.leftMouseDown = wantLeftMouse
                leftChange = wantLeftMouse
                if wantLeftMouse {
                    let now = ContinuousClock.Instant.now
                    if let prev = s.lastLeftClickAt, prev.duration(to: now) < .milliseconds(450) {
                        s.leftClickCount = min(3, s.leftClickCount + 1)
                    } else {
                        s.leftClickCount = 1
                    }
                    s.lastLeftClickAt = now
                }
            }

            var rightChange: Bool? = nil
            if wantRightMouse != s.rightMouseDown {
                s.rightMouseDown = wantRightMouse
                rightChange = wantRightMouse
            }

            return (true, toPress, toRelease, dxInt, dyInt, leftChange, rightChange, s.leftMouseDown, s.rightMouseDown, s.leftClickCount)
        }

        guard actions.isReady else { return }

        for keyCode in actions.up {
            postKeyEvent(keyCode: keyCode, keyDown: false)
        }
        for keyCode in actions.down {
            postKeyEvent(keyCode: keyCode, keyDown: true)
        }
        if let leftDown = actions.leftMouseChange {
            postMouseButton(.left, down: leftDown, clickState: actions.leftClickState)
        }
        if let rightDown = actions.rightMouseChange {
            postMouseButton(.right, down: rightDown, clickState: 1)
        }
        if actions.mouseDeltaX != 0 || actions.mouseDeltaY != 0 {
            postRelativeMouseMove(
                dx: actions.mouseDeltaX,
                dy: actions.mouseDeltaY,
                dragLeft: actions.dragLeft,
                dragRight: actions.dragRight
            )
        }
    }

    private static func computePrecisionMouseDelta(axis: Float, deadZone: Float, maxPixelsPerTick: Float) -> Float {
        let mag = abs(axis)
        guard mag > deadZone else { return 0 }
        let rescaled = max(0, min(1, (mag - deadZone) / max(0.05, 1.0 - deadZone)))
        let curved = 0.62 * rescaled + 0.38 * (rescaled * rescaled)
        return (axis >= 0 ? 1 : -1) * curved * maxPixelsPerTick
    }

    private func releaseAllInputs() {
        let (keys, relLeft, relRight) = lock.withLock { s -> ([UInt16], Bool, Bool) in
            let k = Array(s.heldKeys)
            s.heldKeys.removeAll()
            let l = s.leftMouseDown
            let r = s.rightMouseDown
            s.leftMouseDown = false
            s.rightMouseDown = false
            return (k, l, r)
        }
        for keyCode in keys {
            postKeyEvent(keyCode: keyCode, keyDown: false)
        }
        if relLeft { postMouseButton(.left, down: false) }
        if relRight { postMouseButton(.right, down: false) }
    }

    private func postKeyEvent(keyCode: UInt16, keyDown: Bool) {
        guard let event = CGEvent(keyboardEventSource: eventSource, virtualKey: CGKeyCode(keyCode), keyDown: keyDown) else {
            return
        }
        event.flags = []
        event.post(tap: .cghidEventTap)
    }

    private func postMouseButton(_ button: CGMouseButton, down: Bool, clickState: Int64 = 1) {
        let pos = CGEvent(source: nil)?.location ?? .zero
        let type: CGEventType = switch (button, down) {
        case (.left, true): .leftMouseDown
        case (.left, false): .leftMouseUp
        case (.right, true): .rightMouseDown
        case (.right, false): .rightMouseUp
        default: .otherMouseDown
        }
        guard let event = CGEvent(mouseEventSource: eventSource, mouseType: type, mouseCursorPosition: pos, mouseButton: button) else {
            return
        }
        event.setIntegerValueField(.mouseEventClickState, value: clickState)
        event.post(tap: .cghidEventTap)
    }

    private func postRelativeMouseMove(dx: Int, dy: Int, dragLeft: Bool = false, dragRight: Bool = false) {
        let currentPos = CGEvent(source: nil)?.location ?? CGPoint(x: 400, y: 400)
        var targetPos = CGPoint(x: currentPos.x + Double(dx), y: currentPos.y + Double(dy))

        // Support single- and multi-display setups: clamp against the display containing the cursor
        var displayCount: UInt32 = 0
        var activeDisplay = CGMainDisplayID()
        if CGGetDisplaysWithPoint(targetPos, 1, &activeDisplay, &displayCount) != .success || displayCount == 0 {
            if CGGetDisplaysWithPoint(currentPos, 1, &activeDisplay, &displayCount) != .success || displayCount == 0 {
                activeDisplay = CGMainDisplayID()
            }
            let bounds = CGDisplayBounds(activeDisplay)
            targetPos = CGPoint(
                x: max(bounds.minX + 1, min(bounds.maxX - 1, targetPos.x)),
                y: max(bounds.minY + 1, min(bounds.maxY - 1, targetPos.y))
            )
        }

        let mouseType: CGEventType
        let mouseButton: CGMouseButton
        if dragLeft {
            mouseType = .leftMouseDragged
            mouseButton = .left
        } else if dragRight {
            mouseType = .rightMouseDragged
            mouseButton = .right
        } else {
            mouseType = .mouseMoved
            mouseButton = .left
        }

        guard let event = CGEvent(
            mouseEventSource: eventSource,
            mouseType: mouseType,
            mouseCursorPosition: targetPos,
            mouseButton: mouseButton
        ) else {
            return
        }
        event.setIntegerValueField(.mouseEventDeltaX, value: Int64(dx))
        event.setIntegerValueField(.mouseEventDeltaY, value: Int64(dy))
        event.post(tap: .cghidEventTap)
    }
}
