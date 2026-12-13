package com.drivepad.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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

    Box(modifier = Modifier.fillMaxSize()) {
        InteractiveControllerCanvas(
            layout = layout,
            accumulator = viewModel.stateAccumulator,
            gyroSensor = viewModel.gyroSensor,
            haptics = viewModel.haptics,
            hapticsEnabled = settings.hapticFeedback,
            isPreviewOnly = false,
            stickSensitivity = settings.stickSensitivity,
            stickDeadZone = settings.stickDeadZone,
            touchpadSensitivity = settings.touchpadSensitivity,
            onFlagsChanged = { steeringActive, gyroActive ->
                viewModel.updateActiveFlags(steeringActive, gyroActive)
            },
            onInputChanged = { viewModel.notifyInputChanged() }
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

            if (layout.controls.any { it.steeringConfig.gyroSteeringEnabled }) {
                TextButton(onClick = { viewModel.calibrateGyro() }) {
                    Text("Zero Gyro", fontSize = 11.sp, color = DrivePadColors.AccentCyan)
                }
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
    }
}
