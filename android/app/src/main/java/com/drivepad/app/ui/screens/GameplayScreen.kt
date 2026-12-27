package com.drivepad.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.drivepad.app.domain.model.ConnectionStatus
import com.drivepad.app.domain.model.LayoutOrientation
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.components.InteractiveControllerCanvas
import com.drivepad.app.ui.theme.DrivePadColors

@Composable
fun GameplayScreen(viewModel: DrivePadViewModel) {
    val layout by viewModel.activeLayout.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val connection by viewModel.connectionStatus.collectAsState()
    val latencyMs by viewModel.latencyMs.collectAsState()

    val context = LocalContext.current
    val activity = context as? Activity
    var showSensitivityPanel by remember { mutableStateOf(false) }

    DisposableEffect(layout.orientation, settings.keepScreenAwake) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = when (layout.orientation) {
            LayoutOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            LayoutOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

        if (settings.keepScreenAwake) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        activity?.window?.let { win ->
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            activity?.requestedOrientation = prevOrientation
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.let { win ->
                WindowCompat.getInsetsController(win, win.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val wheelGyroEnabled = layout.controls.any { it.steeringConfig.gyroSteeringEnabled }
    val hasWheelControl = layout.controls.any { it.type == com.drivepad.app.domain.model.ControlType.STEERING_WHEEL }
    val isTouchpadLayout = layout.presetId == com.drivepad.app.domain.model.ControllerPresetId.TOUCHPAD
    var isTouchAreaInteracting by remember(layout.id) { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(layout.id, hasWheelControl, wheelGyroEnabled, isTouchpadLayout, isTouchAreaInteracting) {
        viewModel.updateActiveFlags(
            steeringActive = hasWheelControl,
            gyroActive = wheelGyroEnabled,
            touchpadActive = isTouchpadLayout || isTouchAreaInteracting
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary)
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        InteractiveControllerCanvas(
            layout = layout,
            accumulator = viewModel.stateAccumulator,
            gyroSensor = viewModel.gyroSensor,
            haptics = viewModel.haptics,
            hapticsEnabled = settings.hapticFeedback,
            isPreviewOnly = false,
            steeringSensitivity = settings.steeringSensitivity,
            steeringDeadZone = settings.steeringDeadZone,
            gyroSensitivity = settings.gyroSensitivity,
            stickSensitivity = settings.stickSensitivity,
            stickDeadZone = settings.stickDeadZone,
            touchpadSensitivity = settings.touchpadSensitivity,
            onFlagsChanged = { steeringActive, gyroActive ->
                viewModel.updateActiveFlags(
                    steeringActive = steeringActive,
                    gyroActive = gyroActive,
                    touchpadActive = isTouchpadLayout || isTouchAreaInteracting
                )
            },
            onTouchpadActivityChanged = { active ->
                isTouchAreaInteracting = active
                viewModel.updateActiveFlags(
                    steeringActive = hasWheelControl,
                    gyroActive = wheelGyroEnabled,
                    touchpadActive = isTouchpadLayout || active
                )
            },
            onInputChanged = { viewModel.notifyInputChanged() },
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        )

        // Minimal Translucent Top HUD Pill (never obscures steering wheel or pedals)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
                .clip(CircleShape)
                .background(Color(0xAA0D121A))
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (settings.showTelemetryOverlay) {
                val isConnected = connection is ConnectionStatus.Connected
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) DrivePadColors.AccentGreen else DrivePadColors.AccentAmber)
                )
                Text(
                    text = if (isConnected) {
                        latencyMs?.let { String.format("%.1f ms", it) } ?: "LIVE"
                    } else {
                        "OFFLINE"
                    },
                    color = DrivePadColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (wheelGyroEnabled) {
                TextButton(onClick = { viewModel.calibrateGyro() }) {
                    Text("Zero Gyro", fontSize = 11.sp, color = DrivePadColors.AccentCyan)
                }
            }

            IconButton(
                onClick = { showSensitivityPanel = !showSensitivityPanel },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Adjust Sensitivity",
                    tint = if (showSensitivityPanel) DrivePadColors.AccentCyan else DrivePadColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = { viewModel.exitGameplay() },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Exit Gameplay",
                    tint = DrivePadColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Quick In-Race Sensitivity & Gyro Overlay (adjust Forza/ETS2/Stick/Touchpad without exiting)
        if (showSensitivityPanel) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 46.dp, bottom = 12.dp)
                    .width(340.dp)
                    .heightIn(max = 310.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF0111722))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Sensitivity & Gyro", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DrivePadColors.AccentCyan)
                    TextButton(onClick = { showSensitivityPanel = false }) {
                        Text("Done", fontSize = 11.sp)
                    }
                }
                if (hasWheelControl) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gyroscope Steering", fontSize = 12.sp, color = DrivePadColors.TextPrimary)
                        Switch(
                            checked = wheelGyroEnabled,
                            onCheckedChange = { viewModel.setActiveWheelGyroEnabled(it) }
                        )
                    }
                    if (wheelGyroEnabled) {
                        Text("Gyro Sensitivity: ${String.format("%.2fx", settings.gyroSensitivity)}", fontSize = 11.sp, color = DrivePadColors.TextSecondary)
                        Slider(
                            value = settings.gyroSensitivity.coerceIn(0.4f, 2.5f),
                            onValueChange = { viewModel.updateSettings(settings.copy(gyroSensitivity = it)) },
                            valueRange = 0.4f..2.5f
                        )
                    }
                }
                Text("Steering Wheel: ${String.format("%.2fx", settings.steeringSensitivity)}", fontSize = 11.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.steeringSensitivity.coerceIn(0.4f, 2.2f),
                    onValueChange = { viewModel.updateSettings(settings.copy(steeringSensitivity = it)) },
                    valueRange = 0.4f..2.2f
                )
                Text("Steering Dead Zone: ${(settings.steeringDeadZone * 100f).toInt()}%", fontSize = 11.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.steeringDeadZone.coerceIn(0f, 0.12f),
                    onValueChange = { viewModel.updateSettings(settings.copy(steeringDeadZone = it)) },
                    valueRange = 0f..0.12f
                )
                Text("Analog Stick: ${String.format("%.2fx", settings.stickSensitivity)}", fontSize = 11.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.stickSensitivity.coerceIn(0.6f, 2.0f),
                    onValueChange = { viewModel.updateSettings(settings.copy(stickSensitivity = it)) },
                    valueRange = 0.6f..2.0f
                )
                Text("Touchpad Speed: ${String.format("%.2fx", settings.touchpadSensitivity)}", fontSize = 11.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.touchpadSensitivity.coerceIn(0.5f, 2.5f),
                    onValueChange = { viewModel.updateSettings(settings.copy(touchpadSensitivity = it)) },
                    valueRange = 0.5f..2.5f
                )
            }
        }
    }
}
