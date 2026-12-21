package com.drivepad.app.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.domain.model.ConnectionStatus
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.theme.DrivePadColors

@Composable
fun ConnectionsScreen(viewModel: DrivePadViewModel) {
    val hosts by viewModel.discoveredHosts.collectAsState()
    val status by viewModel.connectionStatus.collectAsState()
    val manualIp by viewModel.manualHostIp.collectAsState()
    val manualPort by viewModel.manualTcpPort.collectAsState()
    val pin by viewModel.pairingPin.collectAsState()
    val latencyMs by viewModel.latencyMs.collectAsState()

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
                        text = "Connections",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = DrivePadColors.TextPrimary
                    )
                    Text(
                        text = "Auto-discovered Windows & macOS companions on your Wi-Fi",
                        fontSize = 12.sp,
                        color = DrivePadColors.TextSecondary
                    )
                }
                LatencyBadge(latencyMs = latencyMs, connected = status is ConnectionStatus.Connected)
            }
        }

        // Discovered Companions
        item {
            Text(
                text = "Discovered Desktop Companions (${hosts.size})",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = DrivePadColors.AccentCyan
            )
        }

        if (hosts.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        text = "Listening for DrivePad Companion on Bonjour & UDP 47801...",
                        fontSize = 13.sp,
                        color = DrivePadColors.TextSecondary
                    )
                    Text(
                        text = "Make sure DrivePad Companion is running on your Windows PC or Mac on the same Wi-Fi, or enter its LAN IP below.",
                        fontSize = 12.sp,
                        color = DrivePadColors.TextMuted
                    )
                }
            }
        } else {
            items(hosts, key = { it.hostAddress }) { host ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(DrivePadColors.BgCard)
                        .border(1.dp, DrivePadColors.BorderSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            viewModel.setManualHostIp(host.hostAddress)
                            viewModel.setManualTcpPort(host.tcpPort.toString())
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Computer, contentDescription = null, tint = DrivePadColors.AccentCyan)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                host.hostName,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = DrivePadColors.TextPrimary
                            )
                            Text(
                                text = "${host.hostAddress}:${host.tcpPort} • ${host.discoveredVia}",
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = DrivePadColors.TextSecondary
                            )
                        }
                    }
                    OutlinedButton(onClick = {
                        viewModel.setManualHostIp(host.hostAddress)
                        viewModel.setManualTcpPort(host.tcpPort.toString())
                        viewModel.connectToHost(host.hostAddress, host.tcpPort, pin)
                    }) {
                        Text("Pair")
                    }
                }
            }
        }

        // Direct Pairing Form
        item {
            SectionCard {
                Text(
                    text = "Manual Pair & Connect",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = DrivePadColors.TextPrimary
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = manualIp,
                    onValueChange = { viewModel.setManualHostIp(it) },
                    label = { Text("Host LAN IP Address (from PC / Mac Dashboard)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { viewModel.setManualTcpPort(it) },
                        label = { Text("TCP Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { viewModel.setPairingPin(it) },
                        label = { Text("6-Digit PIN") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(12.dp))

                when (val s = status) {
                    is ConnectionStatus.Connected -> {
                        Text(
                            text = "Connected to ${s.hostName} (${s.hostAddress}) • Session #${s.sessionId}",
                            fontSize = 12.sp,
                            color = DrivePadColors.AccentGreen
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.disconnect() },
                            colors = ButtonDefaults.buttonColors(containerColor = DrivePadColors.AccentRed),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Disconnect")
                        }
                    }
                    is ConnectionStatus.Connecting -> {
                        Text("Pairing with ${s.hostName}...", fontSize = 12.sp, color = DrivePadColors.AccentAmber)
                    }
                    is ConnectionStatus.Error -> {
                        Text("Error: ${s.message}", fontSize = 12.sp, color = DrivePadColors.AccentRed)
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.connectToHost(manualIp, manualPort.toIntOrNull() ?: 47802, pin)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Retry Connection")
                        }
                    }
                    ConnectionStatus.Disconnected -> {
                        Button(
                            onClick = {
                                viewModel.connectToHost(manualIp, manualPort.toIntOrNull() ?: 47802, pin)
                            },
                            enabled = manualIp.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Connect & Pair", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        }
    }
}
