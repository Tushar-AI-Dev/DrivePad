package com.drivepad.app.domain.model

import com.drivepad.app.protocol.DrivePadAxis
import com.drivepad.app.protocol.DrivePadButton

enum class ControllerPresetId(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String
) {
    XBOX("xbox", "Xbox Controller", "Dual analog sticks, ABXY, triggers, bumpers & D-pad", "Console"),
    PLAYSTATION("playstation", "PlayStation Controller", "DualSense-style Cross/Circle/Square/Triangle & sticks", "Console"),
    GENERIC("generic", "Generic Gamepad", "Universal 4-face-button gamepad for any PC title", "Universal"),
    RACING("racing", "Racing Controller", "Wide steering wheel, throttle/brake pedals & paddle shifts", "Simulation"),
    FORZA("forza", "Forza Horizon / Motorsport", "Smooth racing wheel, rewind, photo, telemetry, clutch & handbrake", "Flagship"),
    ETS2("ets2", "ETS2 Truck Simulator", "Full truck cockpit: 450° wheel, pedals, gears, blinkers, camera & trailer", "Flagship"),
    ETS2_STEERING("ets2_steering", "ETS2 Steering Pro", "Extra-large 1:1 linear wheel & spacious ETS2 driving controls", "Flagship"),
    TOUCHPAD("touchpad", "Laptop Touchpad & Mouse", "Precision 1:1 laptop-style trackpad with tap-to-click & media keys", "Universal"),
    FPS("fps", "FPS Controller", "Dual thumbsticks, ADS/Fire triggers, reload, crouch & sprint", "Action"),
    PLATFORMER("platformer", "Platformer Controller", "Crisp 8-way D-pad, jump/dash/attack face buttons", "Arcade"),
    MINIMAL("minimal", "Minimal Joystick", "Clean single stick + primary action buttons", "Minimal"),
    CUSTOM("custom", "Custom Controller", "Blank-canvas starter layout ready for visual drag-and-drop editing", "Custom");

    companion object {
        fun fromId(id: String): ControllerPresetId = entries.firstOrNull { it.id == id } ?: ETS2
    }
}

enum class ControlType(val displayName: String) {
    BUTTON("Button"),
    ANALOG_STICK("Analog Stick"),
    DPAD("D-Pad"),
    SLIDER("Slider"),
    TRIGGER("Trigger"),
    STEERING_WHEEL("Steering Wheel"),
    TOUCH_AREA("Touch Area")
}

enum class SteeringMode(val label: String) {
    ABSOLUTE("Absolute"),
    RELATIVE("Relative")
}

enum class LayoutOrientation(val label: String) {
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

enum class ResponseCurve(val label: String) {
    LINEAR("Linear"),
    SMOOTH("Smooth (Gamma)"),
    PROGRESSIVE("Progressive S-Curve")
}

data class SteeringConfig(
    val mode: SteeringMode = SteeringMode.RELATIVE,
    val maxRotationDegrees: Float = 450f,
    val sensitivity: Float = 1.0f,
    val deadZone: Float = 0.02f,
    val responseCurve: ResponseCurve = ResponseCurve.SMOOTH,
    val returnToCenterEnabled: Boolean = true,
    val returnToCenterSpeed: Float = 3.2f,
    val gyroSteeringEnabled: Boolean = false,
    val gyroSensitivity: Float = 1.2f
)

data class ControlElement(
    val id: String,
    val type: ControlType,
    val label: String,
    /** Normalized [0..1] horizontal center coordinate */
    val x: Float,
    /** Normalized [0..1] vertical center coordinate */
    val y: Float,
    /** Normalized [0..1] width relative to canvas width */
    val width: Float,
    /** Normalized [0..1] height relative to canvas height */
    val height: Float,
    val rotationDegrees: Float = 0f,
    val colorHex: Long = 0xFF1E2636,
    val accentColorHex: Long = 0xFF2EC7F5,
    val opacity: Float = 0.92f,
    val cornerRadiusDp: Float = 16f,
    val primaryButton: DrivePadButton? = null,
    val axisX: DrivePadAxis? = null,
    val axisY: DrivePadAxis? = null,
    val toggleMode: Boolean = false,
    val reverseOnBrake: Boolean = false,
    val steeringConfig: SteeringConfig = SteeringConfig()
)

data class ControllerLayout(
    val id: String,
    val name: String,
    val presetId: ControllerPresetId,
    val orientation: LayoutOrientation = LayoutOrientation.LANDSCAPE,
    val lastModifiedEpochMs: Long = 0L,
    val gridSpacingNormalized: Float = 0.02f,
    val controls: List<ControlElement>
)

data class DiscoveredHost(
    val hostId: String,
    val hostName: String,
    val hostAddress: String,
    val tcpPort: Int,
    val udpPort: Int,
    val requiresPin: Boolean,
    val discoveredVia: String
)

sealed interface ConnectionStatus {
    data object Disconnected : ConnectionStatus
    data class Connecting(val hostName: String) : ConnectionStatus
    data class Connected(
        val hostName: String,
        val hostAddress: String,
        val sessionId: Long,
        val udpPort: Int,
        val rttMs: Double? = null
    ) : ConnectionStatus
    data class Error(val message: String) : ConnectionStatus
}

data class AppSettings(
    val hapticFeedback: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val packetRateHz: Int = 120,
    val gyroDeadZone: Float = 0.015f,
    val gyroSensitivity: Float = 1.25f,
    val steeringSensitivity: Float = 1.0f,
    val steeringDeadZone: Float = 0.02f,
    val stickSensitivity: Float = 1.25f,
    val stickDeadZone: Float = 0.05f,
    val touchpadSensitivity: Float = 1.15f,
    val autoReconnect: Boolean = true,
    val showTelemetryOverlay: Boolean = true,
    val preferredOrientation: LayoutOrientation = LayoutOrientation.LANDSCAPE
)
