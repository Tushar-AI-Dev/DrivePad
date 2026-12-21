package com.drivepad.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.theme.DrivePadColors

@Composable
fun MyControllersScreen(
    viewModel: DrivePadViewModel,
    onOpenEditor: () -> Unit
) {
    val layouts by viewModel.layouts.collectAsState()
    val activeId by viewModel.activeLayoutId.collectAsState()
    val clipboard = LocalClipboardManager.current

    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonText by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "My Controllers",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = DrivePadColors.TextPrimary
                    )
                    Text(
                        text = "${com.drivepad.app.domain.model.ControllerPresetId.entries.size} built-in presets + custom layouts",
                        fontSize = 12.sp,
                        color = DrivePadColors.TextSecondary
                    )
                }

                OutlinedButton(onClick = { showImportDialog = true }) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Import JSON")
                }
            }
            statusMessage?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 12.sp, color = DrivePadColors.AccentGreen)
            }
        }

        items(layouts, key = { it.id }) { layout ->
            val isActive = layout.id == activeId
            val isBuiltIn = layout.id.startsWith("preset_")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DrivePadColors.BgCard)
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) DrivePadColors.AccentCyan else DrivePadColors.BorderSubtle,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = layout.presetId.category.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = DrivePadColors.AccentAmber
                        )
                        Text(
                            text = layout.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = DrivePadColors.TextPrimary
                        )
                        Text(
                            text = "${layout.presetId.subtitle} • ${layout.controls.size} controls",
                            fontSize = 12.sp,
                            color = DrivePadColors.TextSecondary
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { viewModel.launchGameplay(layout.id) },
                        colors = ButtonDefaults.buttonColors(containerColor = DrivePadColors.AccentCyan)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Play")
                    }

                    OutlinedButton(onClick = {
                        viewModel.selectLayout(layout.id)
                        onOpenEditor()
                    }) {
                        Icon(Icons.Rounded.Edit, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Edit")
                    }

                    IconButton(onClick = {
                        viewModel.duplicateLayout(layout, "${layout.name} Copy")
                        statusMessage = "Duplicated '${layout.name}'"
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate", tint = DrivePadColors.TextSecondary)
                    }

                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(viewModel.exportLayoutJson(layout)))
                        statusMessage = "Copied '${layout.name}' JSON to clipboard"
                    }) {
                        Text("Export", fontSize = 12.sp)
                    }

                    if (!isBuiltIn) {
                        IconButton(onClick = { viewModel.deleteLayout(layout.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = DrivePadColors.AccentRed)
                        }
                    } else {
                        TextButton(onClick = {
                            viewModel.resetPresetToDefault(layout.presetId)
                            statusMessage = "Reset '${layout.name}' to factory default"
                        }) {
                            Text("Reset", fontSize = 12.sp, color = DrivePadColors.TextMuted)
                        }
                    }
                }
            }
        }
    }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Layout JSON") },
            text = {
                OutlinedTextField(
                    value = importJsonText,
                    onValueChange = { importJsonText = it },
                    label = { Text("Paste exported DrivePad layout JSON") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.importLayoutJson(importJsonText) { result ->
                        statusMessage = result.fold(
                            onSuccess = { "Imported '${it.name}'" },
                            onFailure = { "Import failed: ${it.message}" }
                        )
                        showImportDialog = false
                        importJsonText = ""
                    }
                }) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}
