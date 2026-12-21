package com.drivepad.app.ui.screens

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.domain.model.ConnectionStatus
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.theme.DrivePadColors

@Composable
fun HomeScreen(
    viewModel: DrivePadViewModel,
    onNavigateToConnections: () -> Unit,
    onNavigateToEditor: () -> Unit
) {
    val connection by viewModel.connectionStatus.collectAsState()
    val latencyMs by viewModel.latencyMs.collectAsState()
    val layouts by viewModel.layouts.collectAsState()
    val activeLayout by viewModel.activeLayout.collectAsState()
    val recentIds by viewModel.recentLayoutIds.collectAsState()
    val packetsSent by viewModel.packetsSent.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val isUpdateNotificationVisible by viewModel.isUpdateNotificationVisible.collectAsState()
    val isDownloadingUpdate by viewModel.isDownloadingUpdate.collectAsState()
    val updateProgress by viewModel.updateProgress.collectAsState()
    val updateStatusMessage by viewModel.updateStatusMessage.collectAsState()

    val recentLayouts = remember(layouts, recentIds) {
        recentIds.mapNotNull { id -> layouts.firstOrNull { it.id == id } }
    }

    val context = LocalContext.current
    val config = LocalConfiguration.current
    val hasGyro = remember(context) {
        val mgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        mgr?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "DRIVEPAD",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = DrivePadColors.TextPrimary,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "Universal Wi-Fi Game Controller",
                        fontSize = 13.sp,
                        color = DrivePadColors.TextSecondary
                    )
                }

                LatencyBadge(latencyMs = latencyMs, connected = connection is ConnectionStatus.Connected)
            }
        }

        // Direct In-App Update Banner (if newer GitHub Release exists and not snoozed)
        val availUpdate = updateInfo
        if (isUpdateNotificationVisible && availUpdate != null && availUpdate.isUpdateAvailable) {
            item {
                SectionCard {
                    Text(
                        text = "New Update Available: ${availUpdate.releaseTag}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DrivePadColors.AccentCyan
                    )
                    Text(
                        text = updateStatusMessage ?: "Current v${availUpdate.currentVersion} -> ${availUpdate.releaseTag} ready to install directly.",
                        fontSize = 12.sp,
                        color = DrivePadColors.TextSecondary
                    )
                    if (isDownloadingUpdate) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { updateProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.remindLaterForUpdate() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Remind Me Later")
                            }
                            Button(
                                onClick = { viewModel.downloadAndInstallUpdate(context) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Update Now", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Connection Status Card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isConnected = connection is ConnectionStatus.Connected
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isConnected) DrivePadColors.AccentGreen.copy(alpha = 0.16f)
                                    else DrivePadColors.AccentAmber.copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = if (isConnected) DrivePadColors.AccentGreen else DrivePadColors.AccentAmber
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (val c = connection) {
                                    is ConnectionStatus.Connected -> "Connected to ${c.hostName}"
                                    is ConnectionStatus.Connecting -> "Connecting to ${c.hostName}..."
                                    is ConnectionStatus.Error -> "Connection Error"
                                    ConnectionStatus.Disconnected -> "Not Connected to PC / Mac"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = DrivePadColors.TextPrimary
                            )
                            Text(
                                text = when (val c = connection) {
                                    is ConnectionStatus.Connected -> "${c.hostAddress} • UDP ${c.udpPort} • $packetsSent pkts"
                                    is ConnectionStatus.Error -> c.message
                                    else -> "Open Connections to pair with your Windows PC or Mac"
                                },
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = DrivePadColors.TextSecondary
                            )
                        }
                    }

                    OutlinedButton(onClick = onNavigateToConnections) {
                        Text(if (connection is ConnectionStatus.Connected) "Manage" else "Pair Host")
                    }
                }
            }
        }

        // Quick Launch Active Controller
        item {
            SectionCard {
                Text(
                    text = "QUICK LAUNCH CONTROLLER",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = DrivePadColors.AccentCyan
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = activeLayout.name,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = DrivePadColors.TextPrimary
                )
                Text(
                    text = "${activeLayout.controls.size} controls • ${activeLayout.orientation.label} primary",
                    fontSize = 12.sp,
                    color = DrivePadColors.TextSecondary
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.launchGameplay(activeLayout.id) },
                        colors = ButtonDefaults.buttonColors(containerColor = DrivePadColors.AccentCyan)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Launch Gameplay", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onNavigateToEditor) {
                        Text("Customize Layout")
                    }
                }
            }
        }

        // Recently Used Layouts
        item {
            Text(
                text = "Recently Used Layouts",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = DrivePadColors.TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(recentLayouts, key = { it.id }) { layout ->
                    val isSelected = layout.id == activeLayout.id
                    Column(
                        modifier = Modifier
                            .width(190.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(DrivePadColors.BgCard)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) DrivePadColors.AccentCyan else DrivePadColors.BorderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { viewModel.launchGameplay(layout.id) }
                            .padding(14.dp)
                    ) {
                        Text(
                            text = layout.presetId.category.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = DrivePadColors.AccentAmber
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = layout.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = DrivePadColors.TextPrimary
                        )
                        Text(
                            text = "${layout.controls.size} controls",
                            fontSize = 11.sp,
                            color = DrivePadColors.TextMuted
                        )
                    }
                }
            }
        }

        // Saved Controller Profiles
        item {
            Text(
                text = "Saved Controller Profiles (${layouts.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = DrivePadColors.TextPrimary
            )
        }
        items(layouts, key = { it.id }) { layout ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DrivePadColors.BgCard)
                    .border(1.dp, DrivePadColors.BorderSubtle, RoundedCornerShape(12.dp))
                    .clickable { viewModel.selectLayout(layout.id) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        layout.name,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = DrivePadColors.TextPrimary
                    )
                    Text(
                        text = "${layout.presetId.subtitle}",
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = DrivePadColors.TextSecondary
                    )
                }
                Button(
                    onClick = { viewModel.launchGameplay(layout.id) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Use", fontSize = 12.sp)
                }
            }
        }

        // Device Information
        item {
            SectionCard {
                Text(
                    text = "Device Information",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = DrivePadColors.TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Model: ${Build.MANUFACTURER} ${Build.MODEL}",
                    fontSize = 12.sp,
                    color = DrivePadColors.TextSecondary
                )
                Text(
                    text = "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    fontSize = 12.sp,
                    color = DrivePadColors.TextSecondary
                )
                Text(
                    text = "Viewport: ${config.screenWidthDp}x${config.screenHeightDp} dp • Gyroscope: ${if (hasGyro) "Available" else "Unavailable"}",
                    fontSize = 12.sp,
                    color = DrivePadColors.TextSecondary
                )
            }
        }
        }
    }
}

@Composable
fun SectionCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DrivePadColors.BgCard)
            .border(1.dp, DrivePadColors.BorderSubtle, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        content()
    }
}

@Composable
fun LatencyBadge(latencyMs: Double?, connected: Boolean) {
    val label = when {
        !connected -> "OFFLINE"
        latencyMs == null -> "MEASURING..."
        else -> String.format("%.1f ms", latencyMs)
    }
    val color = when {
        !connected -> DrivePadColors.TextMuted
        latencyMs != null && latencyMs < 15.0 -> DrivePadColors.AccentGreen
        else -> DrivePadColors.AccentAmber
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Speed, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)
    }
}
