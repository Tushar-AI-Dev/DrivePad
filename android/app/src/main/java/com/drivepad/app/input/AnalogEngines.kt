package com.drivepad.app.input

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Computes independent continuous analog pedal/trigger values in [0.0, 1.0].
 * Vertical travel from bottom (0.0) to top (1.0) or direct normalized position.
 */
object PedalEngine {
    fun computeTravel(
        localY: Float,
        heightPx: Float,
        deadZone: Float = 0.04f,
        gamma: Float = 1.15f
    ): Float {
        if (heightPx <= 1f) return 0f
        // Top of pedal = 1.0, bottom = 0.0
        val raw = (1f - (localY / heightPx)).coerceIn(0f, 1f)
        return shape(raw, deadZone, gamma)
    }

    fun computeHorizontalTravel(
        localX: Float,
        widthPx: Float,
        deadZone: Float = 0.04f,
        gamma: Float = 1.15f
    ): Float {
        if (widthPx <= 1f) return 0f
        // Left = 0.0, right = 1.0
        val raw = (localX / widthPx).coerceIn(0f, 1f)
        return shape(raw, deadZone, gamma)
    }

    private fun shape(raw: Float, deadZone: Float, gamma: Float): Float {
        if (raw <= deadZone) return 0f
        val rescaled = ((raw - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        return rescaled.pow(gamma).coerceIn(0f, 1f)
    }
}

/**
 * Computes clamped radial analog stick X/Y in [-1.0, +1.0] with radial dead zone.
 */
object AnalogStickEngine {
    data class StickOutput(val x: Float, val y: Float)

    fun computeStick(
        dx: Float,
        dy: Float,
        maxRadiusPx: Float,
        deadZone: Float = 0.05f,
        sensitivity: Float = 1.0f
    ): StickOutput {
        if (maxRadiusPx <= 1f) return StickOutput(0f, 0f)
        val nx = dx / maxRadiusPx
        val ny = dy / maxRadiusPx
        val mag = hypot(nx, ny)
        if (mag <= deadZone) return StickOutput(0f, 0f)

        val clampedMag = (mag * sensitivity.coerceIn(0.5f, 2.5f)).coerceAtMost(1f)
        val rescaled = ((clampedMag - deadZone) / (1f - deadZone).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val scale = rescaled / mag
        return StickOutput(
            x = (nx * scale).coerceIn(-1f, 1f),
            y = (ny * scale).coerceIn(-1f, 1f)
        )
    }

    /** Maps touch offset relative to D-pad center into HID hat switch 0..7 (N..NW) or 0x0F centered. */
    fun computeDPadHat(dx: Float, dy: Float, minRadiusPx: Float): Int {
        val dist = hypot(dx, dy)
        if (dist < minRadiusPx) return 0x0F
        var deg = Math.toDegrees(kotlin.math.atan2(dx.toDouble(), (-dy).toDouble())).toFloat()
        if (deg < 0f) deg += 360f
        val sector = ((deg + 22.5f) / 45f).toInt() % 8
        return sector
    }
}

/**
 * Pure multi-control aggregator so simultaneous multi-touch pointers on steering, accelerator, brake,
 * sticks, and digital buttons never overwrite or interfere with one another.
 */
class LiveControllerStateAccumulator {
    private val activeButtonsByControl = mutableMapOf<String, Int>()
    private val toggleStatesByControl = mutableMapOf<String, Boolean>()
    private val axesByControl = mutableMapOf<String, Map<com.drivepad.app.protocol.DrivePadAxis, Float>>()
    private var dpadHat: Int = 0x0F

    @Synchronized
    fun setControlButton(controlId: String, buttonMask: Int, pressed: Boolean) {
        if (pressed) {
            activeButtonsByControl[controlId] = buttonMask
        } else {
            activeButtonsByControl.remove(controlId)
        }
    }

    @Synchronized
    fun toggleControlButton(controlId: String, buttonMask: Int): Boolean {
        val next = !(toggleStatesByControl[controlId] ?: false)
        toggleStatesByControl[controlId] = next
        if (next) {
            activeButtonsByControl[controlId] = buttonMask
        } else {
            activeButtonsByControl.remove(controlId)
        }
        return next
    }

    @Synchronized
    fun isToggled(controlId: String): Boolean = toggleStatesByControl[controlId] ?: false

    @Synchronized
    fun setControlAxes(controlId: String, values: Map<com.drivepad.app.protocol.DrivePadAxis, Float>) {
        if (values.isEmpty()) {
            axesByControl.remove(controlId)
        } else {
            axesByControl[controlId] = values
        }
    }

    @Synchronized
    fun setDPadHat(hat: Int) {
        dpadHat = hat
    }

    @Synchronized
    fun clearAll() {
        activeButtonsByControl.clear()
        toggleStatesByControl.clear()
        axesByControl.clear()
        dpadHat = 0x0F
    }

    @Synchronized
    fun buildSnapshot(
        sessionId: Long,
        sequence: Long,
        timestampMicros: Long,
        flags: Int
    ): com.drivepad.app.protocol.DrivePadInputState {
        var buttons = 0
        for (mask in activeButtonsByControl.values) {
            buttons = buttons or mask
        }

        var leftX = 0f
        var leftY = 0f
        var rightX = 0f
        var rightY = 0f
        var steering = 0f
        var accelerator = 0f
        var brake = 0f
        var leftTrigger = 0f
        var rightTrigger = 0f

        for (map in axesByControl.values) {
            for ((axis, v) in map) {
                when (axis) {
                    com.drivepad.app.protocol.DrivePadAxis.STEERING -> if (abs(v) > abs(steering)) steering = v
                    com.drivepad.app.protocol.DrivePadAxis.LEFT_STICK_X -> if (abs(v) > abs(leftX)) leftX = v
                    com.drivepad.app.protocol.DrivePadAxis.LEFT_STICK_Y -> if (abs(v) > abs(leftY)) leftY = v
                    com.drivepad.app.protocol.DrivePadAxis.RIGHT_STICK_X -> if (abs(v) > abs(rightX)) rightX = v
                    com.drivepad.app.protocol.DrivePadAxis.RIGHT_STICK_Y -> if (abs(v) > abs(rightY)) rightY = v
                    com.drivepad.app.protocol.DrivePadAxis.ACCELERATOR -> accelerator = maxOf(accelerator, v)
                    com.drivepad.app.protocol.DrivePadAxis.BRAKE -> brake = maxOf(brake, v)
                    com.drivepad.app.protocol.DrivePadAxis.LEFT_TRIGGER -> leftTrigger = maxOf(leftTrigger, v)
                    com.drivepad.app.protocol.DrivePadAxis.RIGHT_TRIGGER -> rightTrigger = maxOf(rightTrigger, v)
                }
            }
        }

        return com.drivepad.app.protocol.DrivePadInputState(
            flags = flags,
            sessionId = sessionId,
            sequence = sequence,
            timestampMicros = timestampMicros,
            buttons = buttons,
            dpadHat = dpadHat,
            leftStickX = leftX,
            leftStickY = leftY,
            rightStickX = rightX,
            rightStickY = rightY,
            steering = steering,
            accelerator = accelerator,
            brake = brake,
            leftTrigger = leftTrigger,
            rightTrigger = rightTrigger
        )
    }
}
