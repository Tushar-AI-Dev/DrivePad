package com.drivepad.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.domain.model.LayoutOrientation
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.theme.DrivePadColors

@Composable
fun SettingsScreen(viewModel: DrivePadViewModel) {
    val settings by viewModel.settings.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary),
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
