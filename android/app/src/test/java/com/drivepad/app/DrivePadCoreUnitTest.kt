package com.drivepad.app

import com.drivepad.app.data.AppUpdater
import com.drivepad.app.domain.model.ControllerPresetId
import org.junit.Assert.assertFalse
import com.drivepad.app.domain.model.PresetFactory
import com.drivepad.app.domain.model.ResponseCurve
import com.drivepad.app.domain.model.SteeringConfig
import com.drivepad.app.domain.model.SteeringMode
import com.drivepad.app.input.AnalogStickEngine
import com.drivepad.app.input.LiveControllerStateAccumulator
import com.drivepad.app.input.PedalEngine
import com.drivepad.app.input.SteeringWheelEngine
import com.drivepad.app.protocol.DrivePadAxis
import com.drivepad.app.protocol.DrivePadButton
import com.drivepad.app.protocol.DrivePadInputState
import com.drivepad.app.protocol.DrivePadPacketCodec
import com.drivepad.app.protocol.DrivePadProtocolConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DrivePadCoreUnitTest {

    @Test
    fun packetCodecRoundTripAndCrcValidation() {
        val codec = DrivePadPacketCodec()
        val input = DrivePadInputState(
            flags = DrivePadProtocolConstants.FLAG_STEERING_ACTIVE,
            sessionId = 0x12345678L,
            sequence = 42L,
            timestampMicros = 9_876_543_210L,
            buttons = DrivePadButton.RB.bitMask or DrivePadButton.INDICATOR_LEFT.bitMask,
            dpadHat = 2,
            leftStickX = -0.5f,
            leftStickY = 0.25f,
            rightStickX = 0.75f,
            rightStickY = -1.0f,
            steering = -0.625f,
            accelerator = 0.85f,
            brake = 0.0f,
            leftTrigger = 0.1f,
            rightTrigger = 0.9f
        )

        val bytes = codec.encodeCopy(input)
        assertEquals(48, bytes.size)
        val decoded = DrivePadPacketCodec.decode(bytes)
        assertEquals(input.sequence, decoded.sequence)
        assertEquals(input.buttons, decoded.buttons)
        assertEquals(input.steering, decoded.steering, 0.0005f)
        assertEquals(input.accelerator, decoded.accelerator, 0.0005f)
        assertEquals(input.rightStickY, decoded.rightStickY, 0.0005f)
    }

    @Test
    fun steeringWheelContinuousUnwrapNoJump() {
        val engine = SteeringWheelEngine(
            SteeringConfig(
                mode = SteeringMode.RELATIVE,
                maxRotationDegrees = 450f,
                sensitivity = 1.0f,
                deadZone = 0.0f,
                responseCurve = ResponseCurve.LINEAR,
                returnToCenterEnabled = false
            )
        )
        engine.onPointerDown(10f, 100f)   // near 174 deg
        engine.onPointerMove(-10f, 100f)  // crosses +-180 deg boundary cleanly
        val out = engine.step(0.016f)
        assertTrue("Expected slight clockwise increment without 360-deg jump, got ${engine.currentWheelDegrees}", abs(engine.currentWheelDegrees) < 30f)
        assertTrue(out in -1f..1f)
    }

    @Test
    fun independentPedalAndMultiTouchIsolation() {
        val acc = LiveControllerStateAccumulator()
        val throttle = PedalEngine.computeTravel(localY = 20f, heightPx = 200f)
        val brake = PedalEngine.computeTravel(localY = 180f, heightPx = 200f)
        acc.setControlAxes("ets2_accel", mapOf(DrivePadAxis.ACCELERATOR to throttle))
        acc.setControlAxes("ets2_brake", mapOf(DrivePadAxis.BRAKE to brake))
        acc.setControlAxes("ets2_wheel", mapOf(DrivePadAxis.STEERING to -0.4f))
        acc.setControlButton("ets2_horn", DrivePadButton.HORN.bitMask, true)

        val snap = acc.buildSnapshot(1L, 1L, 1000L, DrivePadProtocolConstants.FLAG_STEERING_ACTIVE)
        assertTrue(snap.accelerator > 0.8f)
        assertTrue(snap.brake < 0.1f)
        assertEquals(-0.4f, snap.steering, 0.001f)
        assertTrue((snap.buttons and DrivePadButton.HORN.bitMask) != 0)
    }

    @Test
    fun allPresetsHaveValidUniqueControls() {
        val layouts = PresetFactory.allDefaultLayouts()
        assertEquals(ControllerPresetId.entries.size, layouts.size)
        ControllerPresetId.entries.forEach { preset ->
            val found = layouts.first { it.presetId == preset }
            assertTrue("Preset ${preset.title} must have controls", found.controls.isNotEmpty())
        }
        val stick = AnalogStickEngine.computeStick(50f, 0f, 100f, deadZone = 0.1f)
        assertTrue(stick.x > 0.4f)
        assertEquals(0f, stick.y, 0.0001f)

        val horizRight = PedalEngine.computeHorizontalTravel(localX = 180f, widthPx = 200f)
        val horizLeft = PedalEngine.computeHorizontalTravel(localX = 10f, widthPx = 200f)
        assertTrue(horizRight > 0.8f)
        assertTrue(horizLeft < 0.05f)
    }

    @Test
    fun updaterVersionComparisonAndStickSensitivity() {
        assertTrue(AppUpdater.isNewerVersion("1.0.10", "1.0.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0.9", "1.0.9"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0.8", "1.0.9"))

        val base = AnalogStickEngine.computeStick(40f, 0f, 100f, deadZone = 0.05f, sensitivity = 1.0f)
        val boosted = AnalogStickEngine.computeStick(40f, 0f, 100f, deadZone = 0.05f, sensitivity = 1.5f)
        assertTrue("Expected boosted sensitivity output > base output", boosted.x > base.x)

        val forza = PresetFactory.createPresetLayout(ControllerPresetId.FORZA)
        assertTrue(forza.controls.any { it.id == "forza_wheel" })
        assertTrue(forza.controls.any { it.id == "forza_photo" })
        assertTrue(forza.controls.any { it.id == "forza_telem" })
        assertTrue(forza.controls.any { it.primaryButton == DrivePadButton.A })
        assertTrue(forza.controls.any { it.primaryButton == DrivePadButton.Y })

        val ets2 = PresetFactory.createPresetLayout(ControllerPresetId.ETS2)
        assertTrue(ets2.controls.any { it.id == "ets2_trailer" })
        assertTrue(ets2.controls.any { it.id == "ets2_cam" })
        assertTrue(ets2.controls.any { it.id == "ets2_map" })

        val touchpad = PresetFactory.createPresetLayout(ControllerPresetId.TOUCHPAD)
        assertTrue(touchpad.controls.any { it.id == "tp_pad" })
        assertTrue(touchpad.controls.any { it.id == "tp_left_click" && it.axisY == DrivePadAxis.RIGHT_TRIGGER })
        assertTrue(touchpad.controls.any { it.id == "tp_right_click" && it.axisY == DrivePadAxis.LEFT_TRIGGER })

        val touchPacket = DrivePadPacketCodec().encodeCopy(
            DrivePadInputState(
                flags = DrivePadProtocolConstants.FLAG_TOUCHPAD_ACTIVE,
                sessionId = 99L,
                sequence = 7L,
                rightStickX = 0.25f,
                rightStickY = -0.15f,
                rightTrigger = 1.0f
            )
        )
        val decodedTouch = DrivePadPacketCodec.decode(touchPacket)
        assertTrue((decodedTouch.flags and DrivePadProtocolConstants.FLAG_TOUCHPAD_ACTIVE) != 0)
        assertEquals(0.25f, decodedTouch.rightStickX, 0.001f)
        assertEquals(1.0f, decodedTouch.rightTrigger, 0.001f)
    }
}
