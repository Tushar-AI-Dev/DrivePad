package com.drivepad.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.data.AppUpdater
import com.drivepad.app.domain.model.LayoutOrientation
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.theme.DrivePadColors
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(viewModel: DrivePadViewModel) {
    val settings by viewModel.settings.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val isDownloadingUpdate by viewModel.isDownloadingUpdate.collectAsState()
    val updateProgress by viewModel.updateProgress.collectAsState()
    val updateStatusMessage by viewModel.updateStatusMessage.collectAsState()
    val context = LocalContext.current
    val currentVer = AppUpdater.getCurrentVersionName(context)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        item {
            Text(
                text = "Settings",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = DrivePadColors.TextPrimary
            )
            Text(
                text = "Input rate, haptics, gyroscope calibration & screen preferences",
                fontSize = 12.sp,
                color = DrivePadColors.TextSecondary
            )
        }

        item {
            SectionCard {
                SettingSwitchRow(
                    title = "Haptic Feedback",
                    subtitle = "Tactile ticks on button presses, gear shifts, and wheel center",
                    checked = settings.hapticFeedback
                ) {
                    viewModel.updateSettings(settings.copy(hapticFeedback = it))
                }
                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(
                    title = "Keep Screen Awake in Gameplay",
                    subtitle = "Prevents screen dimming while driving",
                    checked = settings.keepScreenAwake
                ) {
                    viewModel.updateSettings(settings.copy(keepScreenAwake = it))
                }
                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(
                    title = "Show Live Telemetry Pill",
                    subtitle = "Displays connection status & latency in gameplay HUD",
                    checked = settings.showTelemetryOverlay
                ) {
                    viewModel.updateSettings(settings.copy(showTelemetryOverlay = it))
                }
                Spacer(Modifier.height(10.dp))
                SettingSwitchRow(
                    title = "Auto-Reconnect on Wi-Fi Drop",
                    subtitle = "Stays connected across app switches; goes offline only when removed from Recents",
                    checked = settings.autoReconnect
                ) {
                    viewModel.updateSettings(settings.copy(autoReconnect = it))
                }
            }
        }

        item {
            SectionCard {
                Text("Steering, Stick & Touchpad Sensitivity", fontWeight = FontWeight.Bold, color = DrivePadColors.TextPrimary)
                Text("Tune Forza / ETS2 steering wheel, analog sticks & camera look speed", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Spacer(Modifier.height(8.dp))

                Text("Steering Wheel Sensitivity: ${String.format("%.2fx", settings.steeringSensitivity)}", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.steeringSensitivity.coerceIn(0.4f, 2.2f),
                    onValueChange = { viewModel.updateSettings(settings.copy(steeringSensitivity = it)) },
                    valueRange = 0.4f..2.2f
                )

                Text("Steering Dead Zone: ${(settings.steeringDeadZone * 100f).roundToInt()}%", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.steeringDeadZone.coerceIn(0f, 0.12f),
                    onValueChange = { viewModel.updateSettings(settings.copy(steeringDeadZone = it)) },
                    valueRange = 0f..0.12f
                )

                Text("Analog Stick Sensitivity: ${String.format("%.2fx", settings.stickSensitivity)}", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.stickSensitivity.coerceIn(0.6f, 2.0f),
                    onValueChange = { viewModel.updateSettings(settings.copy(stickSensitivity = it)) },
                    valueRange = 0.6f..2.0f
                )

                Text("Stick Dead Zone: ${(settings.stickDeadZone * 100f).roundToInt()}%", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.stickDeadZone.coerceIn(0f, 0.20f),
                    onValueChange = { viewModel.updateSettings(settings.copy(stickDeadZone = it)) },
                    valueRange = 0f..0.20f
                )

                Text("Touchpad Look Sensitivity: ${String.format("%.2fx", settings.touchpadSensitivity)}", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.touchpadSensitivity.coerceIn(0.5f, 2.5f),
                    onValueChange = { viewModel.updateSettings(settings.copy(touchpadSensitivity = it)) },
                    valueRange = 0.5f..2.5f
                )

                Text("Gyroscope Steering Sensitivity: ${String.format("%.2fx", settings.gyroSensitivity)}", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Slider(
                    value = settings.gyroSensitivity.coerceIn(0.4f, 2.5f),
                    onValueChange = { viewModel.updateSettings(settings.copy(gyroSensitivity = it)) },
                    valueRange = 0.4f..2.5f
                )
            }
        }

        item {
            SectionCard {
                Text("UDP Input Transmit Rate", fontWeight = FontWeight.Bold, color = DrivePadColors.TextPrimary)
                Text("Higher rates reduce steering latency over strong 5GHz Wi-Fi", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60, 100, 120).forEach { hz ->
                        FilterChip(
                            selected = settings.packetRateHz == hz,
                            onClick = { viewModel.updateSettings(settings.copy(packetRateHz = hz)) },
                            label = { Text("$hz Hz") }
                        )
                    }
                }
            }
        }

        item {
            SectionCard {
                Text("Preferred Orientation", fontWeight = FontWeight.Bold, color = DrivePadColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LayoutOrientation.entries.forEach { orient ->
                        FilterChip(
                            selected = settings.preferredOrientation == orient,
                            onClick = { viewModel.updateSettings(settings.copy(preferredOrientation = orient)) },
                            label = { Text(orient.label) }
                        )
                    }
                }
            }
        }

        item {
            SectionCard {
                Text("Gyroscope Zero Calibration", fontWeight = FontWeight.Bold, color = DrivePadColors.TextPrimary)
                Text("Hold device in comfortable neutral position and tap Calibrate.", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { viewModel.calibrateGyro() }) {
                    Text("Calibrate Gyro Center")
                }
            }
        }

        item {
            SectionCard {
                Text("App Updates (Current v$currentVer)", fontWeight = FontWeight.Bold, color = DrivePadColors.TextPrimary)
                Text(
                    text = updateStatusMessage ?: "Check GitHub Releases and install updates directly without manual browser downloads.",
                    fontSize = 12.sp,
                    color = DrivePadColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                if (isDownloadingUpdate) {
                    LinearProgressIndicator(
                        progress = { updateProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.checkForUpdates(silent = false) },
                            enabled = !isCheckingUpdate
                        ) {
                            Text(if (isCheckingUpdate) "Checking..." else "Check for Updates")
                        }
                        val avail = updateInfo
                        if (avail != null && avail.isUpdateAvailable) {
                            Button(onClick = { viewModel.downloadAndInstallUpdate(context) }) {
                                Text("Install ${avail.releaseTag}")
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = DrivePadColors.TextPrimary)
            Text(subtitle, fontSize = 11.sp, color = DrivePadColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
