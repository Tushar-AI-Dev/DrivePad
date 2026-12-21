package com.drivepad.app.input

import com.drivepad.app.domain.model.ResponseCurve
import com.drivepad.app.domain.model.SteeringConfig
import com.drivepad.app.domain.model.SteeringMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sign

/**
 * Pure, testable continuous analog steering engine.
 *
 * Supports:
 * - Mode A (Absolute): wheel angle tracks pointer polar angle continuously without wrap jumps across +-180 deg.
 * - Mode B (Relative): finger drag rotates wheel incrementally from wherever the user touches.
 * - Optional gyroscope tilt fusion.
 * - Configurable max rotation range (90..900 deg), sensitivity, dead zone, response curve, and return-to-center.
 */
class SteeringWheelEngine(
    private var config: SteeringConfig = SteeringConfig()
) {
    private var rawWheelDegrees: Float = 0f
    private var smoothedOutput: Float = 0f
    private var lastPointerAngleDeg: Float? = null
    private var isTouchActive: Boolean = false
    private var gyroOffsetNorm: Float = 0f

    val currentWheelDegrees: Float get() = rawWheelDegrees
    val currentNormalizedOutput: Float get() = smoothedOutput
    val isUserSteering: Boolean get() = isTouchActive || config.gyroSteeringEnabled

    fun updateConfig(newConfig: SteeringConfig) {
        val maxDeg = newConfig.maxRotationDegrees.coerceIn(90f, 900f)
        config = newConfig.copy(maxRotationDegrees = maxDeg)
        rawWheelDegrees = rawWheelDegrees.coerceIn(-maxDeg, maxDeg)
    }

    fun onPointerDown(dx: Float, dy: Float) {
        isTouchActive = true
        val angle = pointerAngleDegrees(dx, dy)
        lastPointerAngleDeg = angle

        if (config.mode == SteeringMode.ABSOLUTE) {
            // Smoothly step toward absolute angle without discontinuous jump across 180/-180
            val maxDeg = config.maxRotationDegrees
            val targetDeg = (angle * config.sensitivity).coerceIn(-maxDeg, maxDeg)
            val delta = targetDeg - rawWheelDegrees
            rawWheelDegrees = (rawWheelDegrees + delta * 0.65f).coerceIn(-maxDeg, maxDeg)
        }
    }

    fun onPointerMove(dx: Float, dy: Float) {
        val currentAngle = pointerAngleDegrees(dx, dy)
        val prevAngle = lastPointerAngleDeg
        lastPointerAngleDeg = currentAngle

        if (prevAngle == null) return

        val wrappedDelta = normalizeDeltaDegrees(currentAngle - prevAngle)
        val maxDeg = config.maxRotationDegrees

        when (config.mode) {
            SteeringMode.ABSOLUTE -> {
                // Continuous unwrapped multi-turn tracking from pointer movement around hub
                rawWheelDegrees = (rawWheelDegrees + wrappedDelta * config.sensitivity).coerceIn(-maxDeg, maxDeg)
            }
            SteeringMode.RELATIVE -> {
                rawWheelDegrees = (rawWheelDegrees + wrappedDelta * config.sensitivity).coerceIn(-maxDeg, maxDeg)
            }
        }
    }

    fun onPointerUp() {
        isTouchActive = false
        lastPointerAngleDeg = null
    }

    fun updateGyroRollRadians(rollRad: Float) {
        if (!config.gyroSteeringEnabled) {
            gyroOffsetNorm = 0f
            return
        }
        val normalized = (rollRad / (PI.toFloat() / 3f)) * config.gyroSensitivity
        gyroOffsetNorm = normalized.coerceIn(-1f, 1f)
    }

    fun resetCenter() {
        rawWheelDegrees = 0f
        smoothedOutput = 0f
        gyroOffsetNorm = 0f
    }

    /**
     * Advances return-to-center spring and smoothing interpolation for frame delta [dtSeconds].
     * Returns continuous axis value in [-1.0, +1.0].
     */
    fun step(dtSeconds: Float): Float {
        val dt = dtSeconds.coerceIn(0.001f, 0.1f)
        val maxDeg = config.maxRotationDegrees.coerceAtLeast(45f)

        if (!isTouchActive && config.returnToCenterEnabled && abs(rawWheelDegrees) > 0.05f) {
            // Smooth proportional self-centering that gently settles near 0 degrees without harsh snap
            val progress = (abs(rawWheelDegrees) / maxDeg).coerceIn(0.15f, 1f)
            val rate = config.returnToCenterSpeed * (1.8f + 1.1f * progress)
            val decay = (1f - rate * dt).coerceIn(0f, 1f)
            rawWheelDegrees *= decay
            if (abs(rawWheelDegrees) < 0.25f) {
                rawWheelDegrees = 0f
            }
        }

        val touchNorm = (rawWheelDegrees / maxDeg).coerceIn(-1f, 1f)
        val combined = if (config.gyroSteeringEnabled && !isTouchActive) {
            gyroOffsetNorm
        } else if (config.gyroSteeringEnabled) {
            (touchNorm + gyroOffsetNorm * 0.5f).coerceIn(-1f, 1f)
        } else {
            touchNorm
        }

        val shaped = applyDeadZoneAndCurve(combined, config.deadZone, config.responseCurve)
        // Interpolate smoothly between 60 Hz touch frames on the 120 Hz physics loop with negligible lag
        val alpha = (dt * 30f).coerceIn(0.20f, 0.85f)
        smoothedOutput += (shaped - smoothedOutput) * alpha
        if (abs(smoothedOutput) < 0.0005f && shaped == 0f) {
            smoothedOutput = 0f
        }
        return smoothedOutput.coerceIn(-1f, 1f)
    }

    companion object {
        /** Returns angle in [-180, +180] where 0 deg is straight UP (12 o'clock), positive is clockwise right. */
        fun pointerAngleDegrees(dx: Float, dy: Float): Float {
            val rad = atan2(dx.toDouble(), (-dy).toDouble())
            return Math.toDegrees(rad).toFloat()
        }

        /** Unwraps angle delta across +-180 deg boundary so circular rotation never jumps by 360 deg. */
        fun normalizeDeltaDegrees(delta: Float): Float {
            var d = delta
            while (d > 180f) d -= 360f
            while (d < -180f) d += 360f
            return d
        }

        fun applyDeadZoneAndCurve(value: Float, deadZone: Float, curve: ResponseCurve): Float {
            val dz = deadZone.coerceIn(0f, 0.4f)
            val magnitude = abs(value)
            if (magnitude <= dz) return 0f
            val rescaled = ((magnitude - dz) / (1f - dz)).coerceIn(0f, 1f)
            val curved = when (curve) {
                ResponseCurve.LINEAR -> rescaled
                ResponseCurve.SMOOTH -> rescaled.pow(1.30f)
                ResponseCurve.PROGRESSIVE -> {
                    // Cubic S-curve: gentle near center, responsive at full lock
                    val t = rescaled
                    (0.45f * t + 0.55f * (t * t * (3f - 2f * t))).coerceIn(0f, 1f)
                }
            }
            return curved * sign(value)
        }
    }
}
