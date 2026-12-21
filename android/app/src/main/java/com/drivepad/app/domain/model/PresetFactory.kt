package com.drivepad.app.domain.model

import com.drivepad.app.protocol.DrivePadAxis
import com.drivepad.app.protocol.DrivePadButton

object PresetFactory {

    fun allDefaultLayouts(): List<ControllerLayout> =
        ControllerPresetId.entries.map { createPresetLayout(it) }

    fun createPresetLayout(preset: ControllerPresetId): ControllerLayout {
        val controls = when (preset) {
            ControllerPresetId.ETS2 -> ets2Controls()
            ControllerPresetId.ETS2_STEERING -> ets2SteeringProControls()
            ControllerPresetId.XBOX -> consoleGamepadControls(
                aLabel = "A", bLabel = "B", xLabel = "X", yLabel = "Y",
                lbLabel = "LB", rbLabel = "RB", ltLabel = "LT", rtLabel = "RT",
                backLabel = "VIEW", startLabel = "MENU",
                aColor = 0xFF28B463, bColor = 0xFFE74C3C, xColor = 0xFF2E86DE, yColor = 0xFFF1C40F
            )
            ControllerPresetId.PLAYSTATION -> consoleGamepadControls(
                aLabel = "✕", bLabel = "○", xLabel = "□", yLabel = "△",
                lbLabel = "L1", rbLabel = "R1", ltLabel = "L2", rtLabel = "R2",
                backLabel = "CREATE", startLabel = "OPTIONS",
                aColor = 0xFF5DADE2, bColor = 0xFFEC7063, xColor = 0xFFD2B4DE, yColor = 0xFF58D68D
            )
            ControllerPresetId.GENERIC -> consoleGamepadControls(
                aLabel = "1", bLabel = "2", xLabel = "3", yLabel = "4",
                lbLabel = "L1", rbLabel = "R1", ltLabel = "L2", rtLabel = "R2",
                backLabel = "SEL", startLabel = "START",
                aColor = 0xFF2EC7F5, bColor = 0xFF2EC7F5, xColor = 0xFF2EC7F5, yColor = 0xFF2EC7F5
            )
            ControllerPresetId.RACING -> racingControls()
            ControllerPresetId.FORZA -> forzaControls()
            ControllerPresetId.TOUCHPAD -> touchpadControls()
            ControllerPresetId.FPS -> fpsControls()
            ControllerPresetId.PLATFORMER -> platformerControls()
            ControllerPresetId.MINIMAL -> minimalControls()
            ControllerPresetId.CUSTOM -> customStarterControls()
        }

        return ControllerLayout(
            id = "preset_${preset.id}",
            name = preset.title,
            presetId = preset,
            orientation = LayoutOrientation.LANDSCAPE,
            lastModifiedEpochMs = 0L,
            controls = controls
        )
    }

    private fun ets2Controls(): List<ControlElement> = listOf(
        // LEFT SIDE: Large Circular Continuous Steering Wheel
        ControlElement(
            id = "ets2_wheel",
            type = ControlType.STEERING_WHEEL,
            label = "STEERING",
            x = 0.195f, y = 0.60f,
            width = 0.33f, height = 0.64f,
            colorHex = 0xFF141A24,
            accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.STEERING,
            steeringConfig = SteeringConfig(
                mode = SteeringMode.RELATIVE,
                maxRotationDegrees = 450f,
                sensitivity = 1.0f,
                deadZone = 0.015f,
                responseCurve = ResponseCurve.SMOOTH,
                returnToCenterEnabled = true,
                returnToCenterSpeed = 2.8f,
                gyroSteeringEnabled = false
            )
        ),

        // TOP ORGANIZED COCKPIT STRIP: Look, Camera, Map, Blinkers, Hazard, Trailer, Beacon, Pause
        btn("ets2_look_l", "LOOK L", 0.065f, 0.11f, 0.085f, 0.11f, DrivePadButton.LOOK_LEFT, 0xFF232C3D, 0xFF9FB4CC),
        btn("ets2_look_r", "LOOK R", 0.160f, 0.11f, 0.085f, 0.11f, DrivePadButton.LOOK_RIGHT, 0xFF232C3D, 0xFF9FB4CC),
        btn("ets2_cam", "CAM", 0.255f, 0.11f, 0.085f, 0.11f, DrivePadButton.CAMERA_CYCLE, 0xFF1E2634, 0xFF2EC7F5),
        btn("ets2_map", "MAP", 0.350f, 0.11f, 0.085f, 0.11f, DrivePadButton.BACK, 0xFF1E2634, 0xFF2EC7F5),
        btn("ets2_ind_l", "◀ BLINK", 0.450f, 0.11f, 0.090f, 0.11f, DrivePadButton.INDICATOR_LEFT, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("ets2_hazard", "HAZARD", 0.550f, 0.11f, 0.090f, 0.11f, DrivePadButton.HAZARD_LIGHTS, 0xFF331B1E, 0xFFF2555A, toggle = true),
        btn("ets2_ind_r", "BLINK ▶", 0.650f, 0.11f, 0.090f, 0.11f, DrivePadButton.INDICATOR_RIGHT, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("ets2_trailer", "TRAILER", 0.750f, 0.11f, 0.090f, 0.11f, DrivePadButton.CUSTOM_1, 0xFF1E2634, 0xFF32D583),
        btn("ets2_beacon", "BEACON", 0.850f, 0.11f, 0.085f, 0.11f, DrivePadButton.CUSTOM_2, 0xFF2B2016, 0xFFF5A623, toggle = true),
        btn("ets2_pause", "PAUSE", 0.940f, 0.11f, 0.080f, 0.11f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),

        // CENTER CONSOLE COLUMN 1 (x = 0.42): Ignition & Brakes
        btn("ets2_engine", "ENGINE", 0.42f, 0.32f, 0.105f, 0.135f, DrivePadButton.ENGINE_START_STOP, 0xFF1A2A22, 0xFF32D583),
        btn("ets2_park", "PARK BRK", 0.42f, 0.49f, 0.105f, 0.135f, DrivePadButton.PARKING_BRAKE, 0xFF331B1E, 0xFFF2555A, toggle = true),
        btn("ets2_handbrk", "HANDBRK", 0.42f, 0.66f, 0.105f, 0.135f, DrivePadButton.HANDBRAKE, 0xFF2B2016, 0xFFF5A623),
        btn("ets2_engbrk", "ENG BRK", 0.42f, 0.84f, 0.105f, 0.135f, DrivePadButton.ENGINE_BRAKE, 0xFF1E2634, 0xFF2EC7F5),

        // CENTER CONSOLE COLUMN 2 (x = 0.54): Cab Systems
        btn("ets2_lights", "LIGHTS", 0.54f, 0.32f, 0.105f, 0.135f, DrivePadButton.HEADLIGHTS, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("ets2_wipers", "WIPERS", 0.54f, 0.49f, 0.105f, 0.135f, DrivePadButton.WIPERS, 0xFF1E2634, 0xFF2EC7F5, toggle = true),
        btn("ets2_cruise", "CRUISE", 0.54f, 0.66f, 0.105f, 0.135f, DrivePadButton.CRUISE_CONTROL, 0xFF1A2A22, 0xFF32D583, toggle = true),
        btn("ets2_horn", "HORN", 0.54f, 0.84f, 0.105f, 0.135f, DrivePadButton.HORN, 0xFF2B2016, 0xFFF5A623),

        // CENTER CONSOLE COLUMN 3 (x = 0.66): Gearbox & Retarder
        btn("ets2_gear_up", "GEAR +", 0.66f, 0.32f, 0.105f, 0.135f, DrivePadButton.RB, 0xFF192638, 0xFF2EC7F5),
        btn("ets2_gear_dn", "GEAR -", 0.66f, 0.49f, 0.105f, 0.135f, DrivePadButton.LB, 0xFF192638, 0xFF2EC7F5),
        btn("ets2_ret_up", "RET +", 0.66f, 0.66f, 0.105f, 0.135f, DrivePadButton.RETARDER_UP, 0xFF232C3D, 0xFFF5A623),
        btn("ets2_ret_dn", "RET -", 0.66f, 0.84f, 0.105f, 0.135f, DrivePadButton.RETARDER_DOWN, 0xFF232C3D, 0xFFF5A623),

        // RIGHT SIDE TOP: Dashboard & Reset above Pedals
        btn("ets2_dash", "DASH", 0.80f, 0.25f, 0.10f, 0.10f, DrivePadButton.DASHBOARD_NAV, 0xFF1E2634, 0xFF2EC7F5),
        btn("ets2_reset", "RESET", 0.92f, 0.25f, 0.10f, 0.10f, DrivePadButton.VEHICLE_RESET, 0xFF331B1E, 0xFFF2555A),

        // RIGHT SIDE: Analog Brake / Reverse Pedal & Analog Accelerator Pedal (0.0 .. 1.0)
        ControlElement(
            id = "ets2_brake",
            type = ControlType.SLIDER,
            label = "BRAKE / REV",
            x = 0.80f, y = 0.62f,
            width = 0.10f, height = 0.58f,
            colorHex = 0xFF251519,
            accentColorHex = 0xFFF2555A,
            cornerRadiusDp = 18f,
            axisY = DrivePadAxis.BRAKE,
            reverseOnBrake = true
        ),
        ControlElement(
            id = "ets2_accel",
            type = ControlType.SLIDER,
            label = "THROTTLE",
            x = 0.92f, y = 0.61f,
            width = 0.10f, height = 0.60f,
            colorHex = 0xFF14261E,
            accentColorHex = 0xFF32D583,
            cornerRadiusDp = 18f,
            axisY = DrivePadAxis.ACCELERATOR
        )
    )

    private fun ets2SteeringProControls(): List<ControlElement> = listOf(
        // EXTRA-LARGE 1:1 LINEAR STEERING WHEEL (Left 46% of screen)
        ControlElement(
            id = "ets2pro_wheel",
            type = ControlType.STEERING_WHEEL,
            label = "STEERING",
            x = 0.24f, y = 0.56f,
            width = 0.42f, height = 0.78f,
            colorHex = 0xFF121822,
            accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.STEERING,
            steeringConfig = SteeringConfig(
                mode = SteeringMode.RELATIVE,
                maxRotationDegrees = 450f,
                sensitivity = 1.0f,
                deadZone = 0.015f,
                responseCurve = ResponseCurve.LINEAR,
                returnToCenterEnabled = true,
                returnToCenterSpeed = 2.4f,
                gyroSteeringEnabled = false
            )
        ),

        // TOP STEERING STRIP: Look, Blinkers, Hazard, Camera
        btn("ets2pro_look_l", "LOOK L", 0.08f, 0.11f, 0.10f, 0.12f, DrivePadButton.LOOK_LEFT, 0xFF1E2634, 0xFF9FB4CC),
        btn("ets2pro_look_r", "LOOK R", 0.20f, 0.11f, 0.10f, 0.12f, DrivePadButton.LOOK_RIGHT, 0xFF1E2634, 0xFF9FB4CC),
        btn("ets2pro_ind_l", "◀ BLINK", 0.33f, 0.11f, 0.11f, 0.12f, DrivePadButton.INDICATOR_LEFT, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("ets2pro_hazard", "HAZARD", 0.45f, 0.11f, 0.10f, 0.12f, DrivePadButton.HAZARD_LIGHTS, 0xFF331B1E, 0xFFF2555A, toggle = true),
        btn("ets2pro_ind_r", "BLINK ▶", 0.57f, 0.11f, 0.11f, 0.12f, DrivePadButton.INDICATOR_RIGHT, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("ets2pro_cam", "CAM", 0.69f, 0.11f, 0.09f, 0.12f, DrivePadButton.CAMERA_CYCLE, 0xFF1E2634, 0xFF2EC7F5),
        btn("ets2pro_lights", "LIGHTS", 0.80f, 0.11f, 0.10f, 0.12f, DrivePadButton.HEADLIGHTS, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("ets2pro_wipers", "WIPERS", 0.91f, 0.11f, 0.10f, 0.12f, DrivePadButton.WIPERS, 0xFF1E2634, 0xFF2EC7F5, toggle = true),

        // CENTER CONSOLE: Spacious Steering/Driving Controls
        btn("ets2pro_gear_up", "GEAR +", 0.53f, 0.31f, 0.12f, 0.17f, DrivePadButton.RB, 0xFF192638, 0xFF2EC7F5),
        btn("ets2pro_gear_dn", "GEAR -", 0.53f, 0.51f, 0.12f, 0.17f, DrivePadButton.LB, 0xFF192638, 0xFF2EC7F5),
        btn("ets2pro_cruise", "CRUISE", 0.53f, 0.70f, 0.12f, 0.14f, DrivePadButton.CRUISE_CONTROL, 0xFF1A2A22, 0xFF32D583, toggle = true),
        btn("ets2pro_horn", "HORN", 0.53f, 0.86f, 0.12f, 0.14f, DrivePadButton.HORN, 0xFF2B2016, 0xFFF5A623),

        btn("ets2pro_engine", "ENGINE", 0.66f, 0.31f, 0.11f, 0.15f, DrivePadButton.ENGINE_START_STOP, 0xFF1A2A22, 0xFF32D583),
        btn("ets2pro_park", "PARK BRK", 0.66f, 0.49f, 0.11f, 0.15f, DrivePadButton.PARKING_BRAKE, 0xFF331B1E, 0xFFF2555A, toggle = true),
        btn("ets2pro_engbrk", "ENG BRK", 0.66f, 0.68f, 0.11f, 0.15f, DrivePadButton.ENGINE_BRAKE, 0xFF1E2634, 0xFF2EC7F5),
        btn("ets2pro_ret_up", "RET +", 0.66f, 0.86f, 0.11f, 0.14f, DrivePadButton.RETARDER_UP, 0xFF232C3D, 0xFFF5A623),

        // RIGHT SIDE: Wide Tall Pedals
        ControlElement(
            id = "ets2pro_brake",
            type = ControlType.SLIDER,
            label = "BRAKE",
            x = 0.79f, y = 0.58f,
            width = 0.11f, height = 0.66f,
            colorHex = 0xFF251519,
            accentColorHex = 0xFFF2555A,
            cornerRadiusDp = 18f,
            axisY = DrivePadAxis.BRAKE,
            reverseOnBrake = true
        ),
        ControlElement(
            id = "ets2pro_accel",
            type = ControlType.SLIDER,
            label = "THROTTLE",
            x = 0.92f, y = 0.57f,
            width = 0.11f, height = 0.70f,
            colorHex = 0xFF14261E,
            accentColorHex = 0xFF32D583,
            cornerRadiusDp = 18f,
            axisY = DrivePadAxis.ACCELERATOR
        )
    )

    private fun racingControls(): List<ControlElement> = listOf(
        ControlElement(
            id = "race_wheel",
            type = ControlType.STEERING_WHEEL,
            label = "STEER",
            x = 0.22f, y = 0.55f,
            width = 0.35f, height = 0.65f,
            colorHex = 0xFF141A24,
            accentColorHex = 0xFFF5A623,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.STEERING,
            steeringConfig = SteeringConfig(
                mode = SteeringMode.RELATIVE,
                maxRotationDegrees = 270f,
                sensitivity = 1.15f,
                deadZone = 0.02f,
                responseCurve = ResponseCurve.LINEAR,
                returnToCenterEnabled = true,
                returnToCenterSpeed = 3.2f
            )
        ),
        btn("race_shift_dn", "SHIFT -", 0.50f, 0.36f, 0.11f, 0.18f, DrivePadButton.LB, 0xFF1E2634, 0xFF2EC7F5),
        btn("race_shift_up", "SHIFT +", 0.63f, 0.36f, 0.11f, 0.18f, DrivePadButton.RB, 0xFF1E2634, 0xFF2EC7F5),
        btn("race_handbrake", "HANDBRAKE", 0.56f, 0.66f, 0.18f, 0.18f, DrivePadButton.HANDBRAKE, 0xFF331B1E, 0xFFF2555A),
        btn("race_cam", "CAM", 0.47f, 0.14f, 0.10f, 0.11f, DrivePadButton.CAMERA_CYCLE, 0xFF1E2634, 0xFF9FB4CC),
        btn("race_pause", "PAUSE", 0.59f, 0.14f, 0.10f, 0.11f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),
        ControlElement(
            id = "race_brake",
            type = ControlType.SLIDER,
            label = "BRAKE",
            x = 0.78f, y = 0.58f,
            width = 0.10f, height = 0.62f,
            colorHex = 0xFF251519,
            accentColorHex = 0xFFF2555A,
            axisY = DrivePadAxis.BRAKE
        ),
        ControlElement(
            id = "race_throttle",
            type = ControlType.SLIDER,
            label = "GAS",
            x = 0.91f, y = 0.56f,
            width = 0.11f, height = 0.66f,
            colorHex = 0xFF14261E,
            accentColorHex = 0xFF32D583,
            axisY = DrivePadAxis.ACCELERATOR
        )
    )

    private fun forzaControls(): List<ControlElement> = listOf(
        // LEFT SIDE: Smooth Progressive Forza Racing Wheel (240 deg lock, anti-jitter curve)
        ControlElement(
            id = "forza_wheel",
            type = ControlType.STEERING_WHEEL,
            label = "FORZA STEER",
            x = 0.20f, y = 0.58f,
            width = 0.34f, height = 0.66f,
            colorHex = 0xFF151824,
            accentColorHex = 0xFFFF3B6B,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.STEERING,
            steeringConfig = SteeringConfig(
                mode = SteeringMode.RELATIVE,
                maxRotationDegrees = 240f,
                sensitivity = 1.05f,
                deadZone = 0.01f,
                responseCurve = ResponseCurve.PROGRESSIVE,
                returnToCenterEnabled = true,
                returnToCenterSpeed = 3.8f,
                gyroSteeringEnabled = false
            )
        ),

        // TOP SPECIAL FORZA BAR: Map, Camera, Rewind, Photo Mode, Telemetry, Lights, Look Back, Pause
        btn("forza_map", "MAP", 0.065f, 0.11f, 0.090f, 0.11f, DrivePadButton.BACK, 0xFF1E2634, 0xFF9FB4CC),
        btn("forza_cam", "CAM", 0.170f, 0.11f, 0.090f, 0.11f, DrivePadButton.RB, 0xFF1E2634, 0xFF2EC7F5),
        btn("forza_rewind", "REWIND", 0.285f, 0.11f, 0.110f, 0.11f, DrivePadButton.Y, 0xFF2A2116, 0xFFF5A623),
        btn("forza_photo", "PHOTO", 0.405f, 0.11f, 0.100f, 0.11f, DrivePadButton.CUSTOM_2, 0xFF1E2634, 0xFF2EC7F5),
        btn("forza_telem", "TELEMETRY", 0.525f, 0.11f, 0.115f, 0.11f, DrivePadButton.DASHBOARD_NAV, 0xFF1E2634, 0xFF2EC7F5),
        btn("forza_lights", "LIGHTS", 0.645f, 0.11f, 0.095f, 0.11f, DrivePadButton.HEADLIGHTS, 0xFF1E2634, 0xFFF5A623, toggle = true),
        btn("forza_look_b", "LOOK BACK", 0.760f, 0.11f, 0.110f, 0.11f, DrivePadButton.CUSTOM_1, 0xFF1E2634, 0xFF9FB4CC),
        btn("forza_pause", "PAUSE", 0.910f, 0.11f, 0.100f, 0.11f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),

        // CENTER RACING ACTION CLUSTER: Clutch, Shift +/-, Handbrake, Horn, ANNA / Forza Link D-Pad
        btn("forza_clutch", "CLUTCH", 0.45f, 0.31f, 0.115f, 0.15f, DrivePadButton.LB, 0xFF1E2634, 0xFF2EC7F5),
        btn("forza_shift_up", "SHIFT +", 0.59f, 0.31f, 0.125f, 0.15f, DrivePadButton.B, 0xFF18263A, 0xFF2EC7F5),
        btn("forza_shift_dn", "SHIFT -", 0.45f, 0.50f, 0.115f, 0.15f, DrivePadButton.X, 0xFF18263A, 0xFF2EC7F5),
        btn("forza_handbrake", "HANDBRAKE", 0.59f, 0.50f, 0.145f, 0.16f, DrivePadButton.A, 0xFF381622, 0xFFFF3B6B),
        btn("forza_horn", "HORN", 0.45f, 0.73f, 0.115f, 0.15f, DrivePadButton.HORN, 0xFF2B2016, 0xFFF5A623),
        ControlElement(
            id = "forza_dpad",
            type = ControlType.DPAD,
            label = "ANNA",
            x = 0.60f, y = 0.75f,
            width = 0.145f, height = 0.25f,
            colorHex = 0xFF171E2B,
            accentColorHex = 0xFF9FB4CC,
            cornerRadiusDp = 22f
        ),

        // RIGHT SIDE: Analog Brake & Throttle Pedals
        ControlElement(
            id = "forza_brake",
            type = ControlType.SLIDER,
            label = "BRAKE",
            x = 0.79f, y = 0.59f,
            width = 0.10f, height = 0.62f,
            colorHex = 0xFF251519,
            accentColorHex = 0xFFF2555A,
            cornerRadiusDp = 18f,
            axisY = DrivePadAxis.BRAKE
        ),
        ControlElement(
            id = "forza_throttle",
            type = ControlType.SLIDER,
            label = "GAS",
            x = 0.92f, y = 0.57f,
            width = 0.11f, height = 0.66f,
            colorHex = 0xFF14261E,
            accentColorHex = 0xFF32D583,
            cornerRadiusDp = 18f,
            axisY = DrivePadAxis.ACCELERATOR
        )
    )

    private fun touchpadControls(): List<ControlElement> = listOf(
        ControlElement(
            id = "tp_pad",
            type = ControlType.TOUCH_AREA,
            label = "LAPTOP TOUCHPAD",
            x = 0.40f, y = 0.45f,
            width = 0.72f, height = 0.64f,
            colorHex = 0xFF131924,
            accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 20f,
            axisX = DrivePadAxis.RIGHT_STICK_X,
            axisY = DrivePadAxis.RIGHT_STICK_Y
        ),
        ControlElement(
            id = "tp_left_click",
            type = ControlType.TRIGGER,
            label = "LEFT CLICK",
            x = 0.22f, y = 0.87f,
            width = 0.35f, height = 0.15f,
            colorHex = 0xFF182432,
            accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 16f,
            axisY = DrivePadAxis.RIGHT_TRIGGER
        ),
        ControlElement(
            id = "tp_right_click",
            type = ControlType.TRIGGER,
            label = "RIGHT CLICK",
            x = 0.59f, y = 0.87f,
            width = 0.33f, height = 0.15f,
            colorHex = 0xFF182432,
            accentColorHex = 0xFFF5A623,
            cornerRadiusDp = 16f,
            axisY = DrivePadAxis.LEFT_TRIGGER
        ),
        btn("tp_esc", "ESC", 0.87f, 0.18f, 0.18f, 0.14f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),
        btn("tp_enter", "ENTER", 0.87f, 0.36f, 0.18f, 0.15f, DrivePadButton.A, 0xFF14261E, 0xFF32D583),
        ControlElement(
            id = "tp_arrows",
            type = ControlType.DPAD,
            label = "ARROWS",
            x = 0.87f, y = 0.70f,
            width = 0.18f, height = 0.36f,
            colorHex = 0xFF171E2B,
            accentColorHex = 0xFF9FB4CC,
            cornerRadiusDp = 24f
        )
    )

    private fun consoleGamepadControls(
        aLabel: String, bLabel: String, xLabel: String, yLabel: String,
        lbLabel: String, rbLabel: String, ltLabel: String, rtLabel: String,
        backLabel: String, startLabel: String,
        aColor: Long, bColor: Long, xColor: Long, yColor: Long
    ): List<ControlElement> = listOf(
        ControlElement(
            id = "gp_lt", type = ControlType.TRIGGER, label = ltLabel,
            x = 0.12f, y = 0.14f, width = 0.13f, height = 0.14f,
            colorHex = 0xFF1A2230, accentColorHex = 0xFF2EC7F5,
            axisY = DrivePadAxis.LEFT_TRIGGER
        ),
        btn("gp_lb", lbLabel, 0.27f, 0.14f, 0.12f, 0.12f, DrivePadButton.LB, 0xFF1E2634, 0xFF2EC7F5),
        btn("gp_back", backLabel, 0.43f, 0.16f, 0.10f, 0.10f, DrivePadButton.BACK, 0xFF1E2634, 0xFF9FB4CC),
        btn("gp_guide", "HOME", 0.50f, 0.29f, 0.08f, 0.12f, DrivePadButton.GUIDE, 0xFF1E2634, 0xFF2EC7F5),
        btn("gp_start", startLabel, 0.57f, 0.16f, 0.10f, 0.10f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),
        btn("gp_rb", rbLabel, 0.73f, 0.14f, 0.12f, 0.12f, DrivePadButton.RB, 0xFF1E2634, 0xFF2EC7F5),
        ControlElement(
            id = "gp_rt", type = ControlType.TRIGGER, label = rtLabel,
            x = 0.88f, y = 0.14f, width = 0.13f, height = 0.14f,
            colorHex = 0xFF1A2230, accentColorHex = 0xFF32D583,
            axisY = DrivePadAxis.RIGHT_TRIGGER
        ),

        ControlElement(
            id = "gp_lstick", type = ControlType.ANALOG_STICK, label = "LS",
            x = 0.16f, y = 0.46f, width = 0.20f, height = 0.36f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.LEFT_STICK_X, axisY = DrivePadAxis.LEFT_STICK_Y
        ),
        ControlElement(
            id = "gp_dpad", type = ControlType.DPAD, label = "D-PAD",
            x = 0.32f, y = 0.74f, width = 0.17f, height = 0.30f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF9FB4CC,
            cornerRadiusDp = 24f
        ),
        ControlElement(
            id = "gp_rstick", type = ControlType.ANALOG_STICK, label = "RS",
            x = 0.67f, y = 0.74f, width = 0.18f, height = 0.32f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.RIGHT_STICK_X, axisY = DrivePadAxis.RIGHT_STICK_Y
        ),

        btn("gp_y", yLabel, 0.84f, 0.36f, 0.09f, 0.15f, DrivePadButton.Y, 0xFF1E2634, yColor, corner = 999f),
        btn("gp_x", xLabel, 0.75f, 0.50f, 0.09f, 0.15f, DrivePadButton.X, 0xFF1E2634, xColor, corner = 999f),
        btn("gp_b", bLabel, 0.93f, 0.50f, 0.09f, 0.15f, DrivePadButton.B, 0xFF1E2634, bColor, corner = 999f),
        btn("gp_a", aLabel, 0.84f, 0.64f, 0.09f, 0.15f, DrivePadButton.A, 0xFF1E2634, aColor, corner = 999f)
    )

    private fun fpsControls(): List<ControlElement> = listOf(
        ControlElement(
            id = "fps_ads", type = ControlType.TRIGGER, label = "ADS",
            x = 0.12f, y = 0.16f, width = 0.14f, height = 0.16f,
            colorHex = 0xFF1E2634, accentColorHex = 0xFF2EC7F5,
            axisY = DrivePadAxis.LEFT_TRIGGER
        ),
        ControlElement(
            id = "fps_fire", type = ControlType.TRIGGER, label = "FIRE",
            x = 0.88f, y = 0.16f, width = 0.14f, height = 0.16f,
            colorHex = 0xFF331B1E, accentColorHex = 0xFFF2555A,
            axisY = DrivePadAxis.RIGHT_TRIGGER
        ),
        ControlElement(
            id = "fps_move", type = ControlType.ANALOG_STICK, label = "MOVE",
            x = 0.18f, y = 0.58f, width = 0.22f, height = 0.40f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.LEFT_STICK_X, axisY = DrivePadAxis.LEFT_STICK_Y
        ),
        ControlElement(
            id = "fps_aim", type = ControlType.TOUCH_AREA, label = "AIM TRACKPAD",
            x = 0.72f, y = 0.58f, width = 0.30f, height = 0.44f,
            colorHex = 0xFF131924, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 20f,
            axisX = DrivePadAxis.RIGHT_STICK_X, axisY = DrivePadAxis.RIGHT_STICK_Y
        ),
        btn("fps_sprint", "SPRINT", 0.35f, 0.22f, 0.11f, 0.13f, DrivePadButton.L3, 0xFF1E2634, 0xFF32D583),
        btn("fps_reload", "RELOAD", 0.50f, 0.22f, 0.11f, 0.13f, DrivePadButton.X, 0xFF1E2634, 0xFFF5A623),
        btn("fps_swap", "WEAPON", 0.65f, 0.22f, 0.11f, 0.13f, DrivePadButton.Y, 0xFF1E2634, 0xFF2EC7F5),
        btn("fps_jump", "JUMP", 0.92f, 0.44f, 0.11f, 0.17f, DrivePadButton.A, 0xFF1E2634, 0xFF32D583, corner = 999f),
        btn("fps_crouch", "CROUCH", 0.92f, 0.68f, 0.11f, 0.17f, DrivePadButton.B, 0xFF1E2634, 0xFFF5A623, corner = 999f)
    )

    private fun platformerControls(): List<ControlElement> = listOf(
        ControlElement(
            id = "plat_dpad", type = ControlType.DPAD, label = "MOVE",
            x = 0.20f, y = 0.58f, width = 0.24f, height = 0.44f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 28f
        ),
        btn("plat_sel", "SELECT", 0.43f, 0.16f, 0.11f, 0.11f, DrivePadButton.BACK, 0xFF1E2634, 0xFF9FB4CC),
        btn("plat_start", "START", 0.57f, 0.16f, 0.11f, 0.11f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),
        btn("plat_dash", "DASH", 0.72f, 0.44f, 0.13f, 0.22f, DrivePadButton.X, 0xFF1E2634, 0xFF2EC7F5, corner = 999f),
        btn("plat_attack", "ATTACK", 0.88f, 0.44f, 0.13f, 0.22f, DrivePadButton.B, 0xFF331B1E, 0xFFF2555A, corner = 999f),
        btn("plat_jump", "JUMP", 0.80f, 0.72f, 0.15f, 0.26f, DrivePadButton.A, 0xFF14261E, 0xFF32D583, corner = 999f)
    )

    private fun minimalControls(): List<ControlElement> = listOf(
        ControlElement(
            id = "min_stick", type = ControlType.ANALOG_STICK, label = "STICK",
            x = 0.24f, y = 0.55f, width = 0.26f, height = 0.48f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.LEFT_STICK_X, axisY = DrivePadAxis.LEFT_STICK_Y
        ),
        btn("min_start", "MENU", 0.50f, 0.16f, 0.12f, 0.12f, DrivePadButton.START, 0xFF1E2634, 0xFF9FB4CC),
        btn("min_a", "A", 0.74f, 0.62f, 0.14f, 0.25f, DrivePadButton.A, 0xFF14261E, 0xFF32D583, corner = 999f),
        btn("min_b", "B", 0.88f, 0.42f, 0.13f, 0.23f, DrivePadButton.B, 0xFF331B1E, 0xFFF2555A, corner = 999f)
    )

    private fun customStarterControls(): List<ControlElement> = listOf(
        ControlElement(
            id = "cust_stick", type = ControlType.ANALOG_STICK, label = "AXIS",
            x = 0.22f, y = 0.55f, width = 0.22f, height = 0.40f,
            colorHex = 0xFF171E2B, accentColorHex = 0xFF2EC7F5,
            cornerRadiusDp = 999f,
            axisX = DrivePadAxis.LEFT_STICK_X, axisY = DrivePadAxis.LEFT_STICK_Y
        ),
        btn("cust_btn1", "BTN A", 0.78f, 0.58f, 0.13f, 0.22f, DrivePadButton.A, 0xFF1E2634, 0xFF32D583, corner = 999f),
        btn("cust_btn2", "BTN B", 0.88f, 0.36f, 0.12f, 0.20f, DrivePadButton.B, 0xFF1E2634, 0xFFF2555A, corner = 999f)
    )

    private fun btn(
        id: String,
        label: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        button: DrivePadButton,
        bg: Long,
        accent: Long,
        corner: Float = 14f,
        toggle: Boolean = false
    ) = ControlElement(
        id = id,
        type = ControlType.BUTTON,
        label = label,
        x = x,
        y = y,
        width = w,
        height = h,
        colorHex = bg,
        accentColorHex = accent,
        cornerRadiusDp = corner,
        primaryButton = button,
        toggleMode = toggle
    )
}
