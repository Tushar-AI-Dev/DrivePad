package com.drivepad.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.domain.model.ControlElement
import com.drivepad.app.domain.model.ControlType
import com.drivepad.app.domain.model.ControllerLayout
import com.drivepad.app.domain.model.LayoutOrientation
import com.drivepad.app.domain.model.ResponseCurve
import com.drivepad.app.domain.model.SteeringMode
import com.drivepad.app.protocol.DrivePadAxis
import com.drivepad.app.protocol.DrivePadButton
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.components.InteractiveControllerCanvas
import com.drivepad.app.ui.theme.DrivePadColors
import java.util.UUID
import kotlin.math.roundToInt

private val COLOR_SWATCHES = listOf(
    0xFF141A24, 0xFF1E2636, 0xFF251519, 0xFF14261E, 0xFF2B2016, 0xFF2EC7F5, 0xFFF5A623, 0xFF32D583, 0xFFF2555A
)

@Composable
fun LayoutEditorScreen(viewModel: DrivePadViewModel) {
    val activeLayout by viewModel.activeLayout.collectAsState()
    val settings by viewModel.settings.collectAsState()

    var selectedControlId by remember(activeLayout.id) {
        mutableStateOf(activeLayout.controls.firstOrNull()?.id)
    }
    var isPreviewMode by remember { mutableStateOf(false) }
    var snapToGrid by remember { mutableStateOf(true) }
    var showAddMenu by remember { mutableStateOf(false) }

    val selectedControl = activeLayout.controls.firstOrNull { it.id == selectedControlId }

    fun commitUpdate(updated: ControllerLayout) {
        viewModel.saveLayout(updated)
    }

    fun updateControl(control: ControlElement) {
        val updatedControls = activeLayout.controls.map { if (it.id == control.id) control else it }
        commitUpdate(activeLayout.copy(controls = updatedControls))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Editor Header Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Layout Editor",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = DrivePadColors.TextPrimary
            )

            Box {
                Button(onClick = { showAddMenu = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Add Control")
                }
                DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                    ControlType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.displayName) },
                            onClick = {
                                showAddMenu = false
                                val created = createDefaultControl(type)
                                commitUpdate(activeLayout.copy(controls = activeLayout.controls + created))
                                selectedControlId = created.id
                            }
                        )
                    }
                }
            }

            FilterChip(
                selected = isPreviewMode,
                onClick = { isPreviewMode = !isPreviewMode },
                label = { Text(if (isPreviewMode) "Live Preview" else "Edit Mode") },
                leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )

            FilterChip(
                selected = snapToGrid,
                onClick = { snapToGrid = !snapToGrid },
                label = { Text("Snap Grid") }
            )

            FilterChip(
                selected = activeLayout.orientation == LayoutOrientation.LANDSCAPE,
                onClick = {
                    val next = if (activeLayout.orientation == LayoutOrientation.LANDSCAPE) {
                        LayoutOrientation.PORTRAIT
                    } else {
                        LayoutOrientation.LANDSCAPE
                    }
                    commitUpdate(activeLayout.copy(orientation = next))
                },
                label = { Text(activeLayout.orientation.label) }
            )

            Button(
                onClick = { viewModel.launchGameplay(activeLayout.id) },
                colors = ButtonDefaults.buttonColors(containerColor = DrivePadColors.AccentGreen)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Play Mode", fontWeight = FontWeight.Bold)
            }
        }

        // Visual Canvas (Responsive Landscape/Portrait Aspect Preview)
        val aspectRatio = if (activeLayout.orientation == LayoutOrientation.LANDSCAPE) 16f / 9f else 9f / 14f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, DrivePadColors.BorderSubtle, RoundedCornerShape(16.dp))
        ) {
            if (isPreviewMode) {
                InteractiveControllerCanvas(
                    layout = activeLayout,
                    accumulator = viewModel.stateAccumulator,
                    gyroSensor = viewModel.gyroSensor,
                    haptics = viewModel.haptics,
                    hapticsEnabled = settings.hapticFeedback,
                    isPreviewOnly = false
                )
            } else {
                EditorDragCanvas(
                    layout = activeLayout,
                    selectedControlId = selectedControlId,
                    snapToGrid = snapToGrid,
                    onSelectControl = { selectedControlId = it },
                    onMoveControl = { moved -> updateControl(moved) }
                )
            }
        }

        // Selected Control Inspector
        if (selectedControl != null && !isPreviewMode) {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Inspector: ${selectedControl.type.displayName}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DrivePadColors.AccentCyan
                    )
                    IconButton(onClick = {
                        val remaining = activeLayout.controls.filterNot { it.id == selectedControl.id }
                        commitUpdate(activeLayout.copy(controls = remaining))
                        selectedControlId = remaining.firstOrNull()?.id
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Control", tint = DrivePadColors.AccentRed)
                    }
                }

                OutlinedTextField(
                    value = selectedControl.label,
                    onValueChange = { updateControl(selectedControl.copy(label = it)) },
                    label = { Text("Control Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                EditorSlider("Width", selectedControl.width, 0.05f..0.55f) {
                    updateControl(selectedControl.copy(width = it))
                }
                EditorSlider("Height", selectedControl.height, 0.06f..0.80f) {
                    updateControl(selectedControl.copy(height = it))
                }
                EditorSlider("Rotation (${selectedControl.rotationDegrees.roundToInt()}°)", selectedControl.rotationDegrees, -180f..180f) {
                    updateControl(selectedControl.copy(rotationDegrees = it))
                }
                EditorSlider("Opacity (${(selectedControl.opacity * 100).roundToInt()}%)", selectedControl.opacity, 0.25f..1.0f) {
                    updateControl(selectedControl.copy(opacity = it))
                }
                EditorSlider("Corner Radius (${selectedControl.cornerRadiusDp.roundToInt()} dp)", selectedControl.cornerRadiusDp, 0f..64f) {
                    updateControl(selectedControl.copy(cornerRadiusDp = it))
                }
                EditorSlider("Grid Spacing", activeLayout.gridSpacingNormalized, 0.01f..0.08f) {
                    commitUpdate(activeLayout.copy(gridSpacingNormalized = it))
                }

                Text("Accent Color", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLOR_SWATCHES.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedControl.accentColorHex == hex) 2.dp else 1.dp,
                                    color = if (selectedControl.accentColorHex == hex) Color.White else DrivePadColors.BorderSubtle,
                                    shape = CircleShape
                                )
                                .clickable { updateControl(selectedControl.copy(accentColorHex = hex)) }
                        )
                    }
                }

                if (selectedControl.type == ControlType.BUTTON) {
                    Spacer(Modifier.height(10.dp))
                    ButtonBindingPicker(
                        selected = selectedControl.primaryButton,
                        onSelected = { updateControl(selectedControl.copy(primaryButton = it)) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Toggle Switch Mode (Indicators / Lights / Cruise)", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                        Switch(
                            checked = selectedControl.toggleMode,
                            onCheckedChange = { updateControl(selectedControl.copy(toggleMode = it)) }
                        )
                    }
                }

                if (selectedControl.type == ControlType.STEERING_WHEEL) {
                    Spacer(Modifier.height(10.dp))
                    SteeringConfigEditor(
                        control = selectedControl,
                        onUpdate = { updateControl(it) }
                    )
                }

                if (selectedControl.type == ControlType.SLIDER || selectedControl.type == ControlType.TRIGGER) {
                    Spacer(Modifier.height(8.dp))
                    AxisBindingPicker(
                        title = "Output Axis",
                        selected = selectedControl.axisY ?: selectedControl.axisX,
                        onSelected = { updateControl(selectedControl.copy(axisY = it)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorDragCanvas(
    layout: ControllerLayout,
    selectedControlId: String?,
    snapToGrid: Boolean,
    onSelectControl: (String) -> Unit,
    onMoveControl: (ControlElement) -> Unit
) {
    val density = LocalDensity.current
    val gridStep = layout.gridSpacingNormalized.coerceAtLeast(0.01f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary)
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cols = (1f / gridStep).toInt().coerceIn(4, 40)
            for (i in 1 until cols) {
                val x = size.width * (i.toFloat() / cols)
                drawLine(Color.White.copy(alpha = 0.05f), Offset(x, 0f), Offset(x, size.height))
            }
            val rows = (cols * 0.6f).toInt().coerceIn(4, 30)
            for (j in 1 until rows) {
                val y = size.height * (j.toFloat() / rows)
                drawLine(Color.White.copy(alpha = 0.05f), Offset(0f, y), Offset(size.width, y))
            }
        }

        layout.controls.forEach { control ->
            val cw = (control.width * wPx).coerceAtLeast(36f)
            val ch = (control.height * hPx).coerceAtLeast(32f)
            val left = (control.x * wPx - cw / 2f).roundToInt()
            val top = (control.y * hPx - ch / 2f).roundToInt()
            val isSelected = control.id == selectedControlId

            Box(
                modifier = Modifier
                    .offset { IntOffset(left, top) }
                    .size(with(density) { cw.toDp() }, with(density) { ch.toDp() })
                    .rotate(control.rotationDegrees)
                    .alpha(control.opacity)
                    .clip(RoundedCornerShape(control.cornerRadiusDp.dp))
                    .background(Color(control.colorHex))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) DrivePadColors.AccentAmber else Color(control.accentColorHex).copy(alpha = 0.6f),
                        shape = RoundedCornerShape(control.cornerRadiusDp.dp)
                    )
                    .pointerInput(control.id, snapToGrid, gridStep, wPx, hPx) {
                        detectDragGestures(
                            onDragStart = { onSelectControl(control.id) },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                var nx = (control.x + dragAmount.x / wPx).coerceIn(0.05f, 0.95f)
                                var ny = (control.y + dragAmount.y / hPx).coerceIn(0.06f, 0.94f)
                                if (snapToGrid) {
                                    nx = (nx / gridStep).roundToInt() * gridStep
                                    ny = (ny / gridStep).roundToInt() * gridStep
                                }
                                onMoveControl(control.copy(x = nx, y = ny))
                            }
                        )
                    }
                    .clickable { onSelectControl(control.id) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = control.label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = DrivePadColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun SteeringConfigEditor(
    control: ControlElement,
    onUpdate: (ControlElement) -> Unit
) {
    val cfg = control.steeringConfig
    Text("Steering Wheel Tuning", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DrivePadColors.AccentAmber)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SteeringMode.entries.forEach { mode ->
            FilterChip(
                selected = cfg.mode == mode,
                onClick = { onUpdate(control.copy(steeringConfig = cfg.copy(mode = mode))) },
                label = { Text(mode.label) }
            )
        }
    }

    EditorSlider("Max Rotation: ${cfg.maxRotationDegrees.roundToInt()}°", cfg.maxRotationDegrees, 90f..900f) {
        onUpdate(control.copy(steeringConfig = cfg.copy(maxRotationDegrees = it)))
    }
    EditorSlider("Sensitivity: ${String.format("%.2f", cfg.sensitivity)}", cfg.sensitivity, 0.4f..2.5f) {
        onUpdate(control.copy(steeringConfig = cfg.copy(sensitivity = it)))
    }
    EditorSlider("Dead Zone: ${String.format("%.2f", cfg.deadZone)}", cfg.deadZone, 0f..0.2f) {
        onUpdate(control.copy(steeringConfig = cfg.copy(deadZone = it)))
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ResponseCurve.entries.forEach { curve ->
            FilterChip(
                selected = cfg.responseCurve == curve,
                onClick = { onUpdate(control.copy(steeringConfig = cfg.copy(responseCurve = curve))) },
                label = { Text(curve.label, fontSize = 11.sp) }
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Return-to-Center", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
        Switch(
            checked = cfg.returnToCenterEnabled,
            onCheckedChange = { onUpdate(control.copy(steeringConfig = cfg.copy(returnToCenterEnabled = it))) }
        )
    }

    if (cfg.returnToCenterEnabled) {
        EditorSlider("Centering Speed: ${String.format("%.1f", cfg.returnToCenterSpeed)}", cfg.returnToCenterSpeed, 0.8f..6.0f) {
            onUpdate(control.copy(steeringConfig = cfg.copy(returnToCenterSpeed = it)))
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Gyroscope Steering", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
        Switch(
            checked = cfg.gyroSteeringEnabled,
            onCheckedChange = { onUpdate(control.copy(steeringConfig = cfg.copy(gyroSteeringEnabled = it))) }
        )
    }
}

@Composable
private fun ButtonBindingPicker(selected: DrivePadButton?, onSelected: (DrivePadButton) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text("Button Mapping: ${selected?.displayName ?: "Select"}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DrivePadButton.entries.forEach { btn ->
                DropdownMenuItem(
                    text = { Text(btn.displayName) },
                    onClick = {
                        expanded = false
                        onSelected(btn)
                    }
                )
            }
        }
    }
}

@Composable
private fun AxisBindingPicker(title: String, selected: DrivePadAxis?, onSelected: (DrivePadAxis) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text("$title: ${selected?.displayName ?: "Select"}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DrivePadAxis.entries.forEach { axis ->
                DropdownMenuItem(
                    text = { Text(axis.displayName) },
                    onClick = {
                        expanded = false
                        onSelected(axis)
                    }
                )
            }
        }
    }
}

@Composable
private fun EditorSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, fontSize = 12.sp, color = DrivePadColors.TextSecondary)
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

private fun createDefaultControl(type: ControlType): ControlElement {
    val id = "ctrl_${UUID.randomUUID().toString().take(6)}"
    return when (type) {
        ControlType.BUTTON -> ControlElement(
            id = id, type = type, label = "BTN", x = 0.5f, y = 0.5f, width = 0.11f, height = 0.14f,
            primaryButton = DrivePadButton.CUSTOM_1
        )
        ControlType.ANALOG_STICK -> ControlElement(
            id = id, type = type, label = "STICK", x = 0.5f, y = 0.5f, width = 0.20f, height = 0.34f,
            cornerRadiusDp = 999f, axisX = DrivePadAxis.LEFT_STICK_X, axisY = DrivePadAxis.LEFT_STICK_Y
        )
        ControlType.DPAD -> ControlElement(
            id = id, type = type, label = "D-PAD", x = 0.5f, y = 0.5f, width = 0.18f, height = 0.30f
        )
        ControlType.SLIDER -> ControlElement(
            id = id, type = type, label = "PEDAL", x = 0.5f, y = 0.5f, width = 0.10f, height = 0.50f,
            axisY = DrivePadAxis.ACCELERATOR
        )
        ControlType.TRIGGER -> ControlElement(
            id = id, type = type, label = "TRIG", x = 0.5f, y = 0.5f, width = 0.14f, height = 0.16f,
            axisY = DrivePadAxis.RIGHT_TRIGGER
        )
        ControlType.STEERING_WHEEL -> ControlElement(
            id = id, type = type, label = "WHEEL", x = 0.30f, y = 0.55f, width = 0.32f, height = 0.60f,
            cornerRadiusDp = 999f, axisX = DrivePadAxis.STEERING
        )
        ControlType.TOUCH_AREA -> ControlElement(
            id = id, type = type, label = "TOUCHPAD", x = 0.5f, y = 0.5f, width = 0.26f, height = 0.36f,
            axisX = DrivePadAxis.RIGHT_STICK_X, axisY = DrivePadAxis.RIGHT_STICK_Y
        )
    }
}
