package com.drivepad.app.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Surface
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

class GyroscopeSteeringSensor(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)

    private var rawAngleRad: Float = 0f
    private var zeroOffsetRad: Float = 0f
    private var hasInitialSample: Boolean = false
    private var filteredRollRad: Float = 0f

    @Volatile
    var currentRollRadians: Float = 0f
        private set

    fun start() {
        hasInitialSample = false
        filteredRollRad = 0f
        currentRollRadians = 0f
        rotationSensor?.let {
            // 10,000 us (~100 Hz) for smooth, low-latency steering updates
            val ok = sensorManager?.registerListener(this, it, 10_000) ?: false
            if (!ok) {
                sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        hasInitialSample = false
        filteredRollRad = 0f
        currentRollRadians = 0f
    }

    fun calibrateCenter() {
        zeroOffsetRad = rawAngleRad
        filteredRollRad = 0f
        currentRollRadians = 0f
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotation(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR) return
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

        val axisX: Int
        val axisY: Int
        when (currentDisplayRotation()) {
            Surface.ROTATION_90 -> {
                axisX = SensorManager.AXIS_Y
                axisY = SensorManager.AXIS_MINUS_X
            }
            Surface.ROTATION_180 -> {
                axisX = SensorManager.AXIS_MINUS_X
                axisY = SensorManager.AXIS_MINUS_Y
            }
            Surface.ROTATION_270 -> {
                axisX = SensorManager.AXIS_MINUS_Y
                axisY = SensorManager.AXIS_X
            }
            else -> {
                axisX = SensorManager.AXIS_X
                axisY = SensorManager.AXIS_Y
            }
        }

        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)

        // World +Z (up opposite gravity) projected onto screen X (remappedMatrix[6]) and screen Y (remappedMatrix[7]).
        // Steering wheel clockwise tilt tilts screen right down -> remappedMatrix[6] becomes negative -> positive angle.
        val upScreenX = remappedMatrix[6]
        val upScreenY = remappedMatrix[7]
        val magSq = upScreenX * upScreenX + upScreenY * upScreenY
        if (magSq < 0.04f) {
            // Device is held nearly flat parallel to table; avoid wild yaw/gimbal noise
            return
        }

        val angle = atan2(-upScreenX.toDouble(), upScreenY.toDouble()).toFloat()
        rawAngleRad = angle
        if (!hasInitialSample) {
            hasInitialSample = true
            zeroOffsetRad = angle
            filteredRollRad = 0f
            currentRollRadians = 0f
            return
        }

        var delta = angle - zeroOffsetRad
        val pi = PI.toFloat()
        while (delta > pi) delta -= 2f * pi
        while (delta < -pi) delta += 2f * pi

        // Smooth low-pass filter removes hand tremor while staying snappy
        filteredRollRad += (delta - filteredRollRad) * 0.28f
        if (abs(filteredRollRad) < 0.004f) {
            filteredRollRad = 0f
        }
        currentRollRadians = filteredRollRad
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

class HapticFeedbackController(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun tick(enabled: Boolean) {
        if (!enabled || vibrator?.hasVibrator() != true) return
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }

    fun click(enabled: Boolean) {
        if (!enabled || vibrator?.hasVibrator() != true) return
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    }
}
