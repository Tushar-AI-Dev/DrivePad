package com.drivepad.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val COLOR_SWATCHES = listOf(
    0xFF141A24, 0xFF1E2636, 0xFF251519, 0xFF14261E, 0xFF2B2016, 0xFF2EC7F5, 0xFFF5A623, 0xFF32D583, 0xFFF2555A
)

@Composable
fun LayoutEditorScreen(viewModel: DrivePadViewModel) {
    val activeLayout by viewModel.activeLayout.collectAsState()
    val settings by viewModel.settings.collectAsState()

    // Local in-memory draft layout so drag/resize/sliders run at 60-120fps without DataStore/TCP lag.
    var draftLayout by remember(activeLayout.id) { mutableStateOf(activeLayout) }
    var isCanvasInteracting by remember { mutableStateOf(false) }
    var hasPendingSave by remember { mutableStateOf(false) }
    var lastLocalMutationMs by remember(activeLayout.id) { mutableStateOf(0L) }

    LaunchedEffect(activeLayout) {
        // Only sync from repository if we switched layouts or haven't made recent local edits that could race with DataStore emissions.
        val recentlyMutatedLocally = System.currentTimeMillis() - lastLocalMutationMs < 1500L
        if (activeLayout.id != draftLayout.id || (!isCanvasInteracting && !hasPendingSave && !recentlyMutatedLocally)) {
            draftLayout = activeLayout
        }
    }

    LaunchedEffect(draftLayout, isCanvasInteracting, hasPendingSave) {
        if (hasPendingSave && !isCanvasInteracting) {
            delay(250L)
            viewModel.saveLayout(draftLayout)
            hasPendingSave = false
        }
    }

    val latestDraft by rememberUpdatedState(draftLayout)
    val latestPending by rememberUpdatedState(hasPendingSave)
    DisposableEffect(Unit) {
        onDispose {
            if (latestPending) {
                viewModel.saveLayout(latestDraft)
            }
        }
    }

    var selectedControlId by remember(activeLayout.id) {
        mutableStateOf(activeLayout.controls.firstOrNull()?.id)
    }
    var isPreviewMode by remember { mutableStateOf(false) }
    var snapToGrid by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }

    val selectedControl = draftLayout.controls.firstOrNull { it.id == selectedControlId }

    fun mutateDraft(immediateSave: Boolean = false, transform: (ControllerLayout) -> ControllerLayout) {
        val updated = transform(draftLayout)
        draftLayout = updated
        lastLocalMutationMs = System.currentTimeMillis()
        if (immediateSave) {
            hasPendingSave = false
            viewModel.saveLayout(updated)
        } else {
            hasPendingSave = true
        }
    }

    fun mutateControl(controlId: String, immediateSave: Boolean = false, transform: (ControlElement) -> ControlElement) {
        mutateDraft(immediateSave = immediateSave) { current ->
            current.copy(controls = current.controls.map { if (it.id == controlId) transform(it) else it })
        }
    }

    fun updateDraft(updated: ControllerLayout, immediateSave: Boolean = false) {
        mutateDraft(immediateSave = immediateSave) { updated }
    }

    fun updateControl(control: ControlElement, immediateSave: Boolean = false) {
        mutateControl(control.id, immediateSave = immediateSave) { control }
    }

    fun flushPendingSaveNow() {
        if (hasPendingSave) {
            hasPendingSave = false
            viewModel.saveLayout(draftLayout)
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary)
            .verticalScroll(scrollState, enabled = !isCanvasInteracting)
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
                                lateinit var createdId: String
                                mutateDraft(immediateSave = true) { cur ->
                                    val created = createDefaultControl(type, cur.controls.size)
                                    createdId = created.id
                                    cur.copy(controls = cur.controls + created)
                                }
                                selectedControlId = createdId
                            }
                        )
                    }
                }
            }

            FilterChip(
                selected = isPreviewMode,
                onClick = {
                    flushPendingSaveNow()
                    isPreviewMode = !isPreviewMode
                },
                label = { Text(if (isPreviewMode) "Live Preview" else "Edit Mode") },
                leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )

            FilterChip(
                selected = snapToGrid,
                onClick = { snapToGrid = !snapToGrid },
                label = { Text("Snap Grid") }
            )

            FilterChip(
                selected = draftLayout.orientation == LayoutOrientation.LANDSCAPE,
                onClick = {
                    val next = if (draftLayout.orientation == LayoutOrientation.LANDSCAPE) {
                        LayoutOrientation.PORTRAIT
                    } else {
                        LayoutOrientation.LANDSCAPE
                    }
                    updateDraft(draftLayout.copy(orientation = next), immediateSave = true)
                },
                label = { Text(draftLayout.orientation.label) }
            )

            Button(
                onClick = {
                    flushPendingSaveNow()
                    viewModel.launchGameplay(draftLayout.id)
                },
                colors = ButtonDefaults.buttonColors(containerColor = DrivePadColors.AccentGreen)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Play Mode", fontWeight = FontWeight.Bold)
            }
        }

        // Visual Canvas (Responsive Landscape/Portrait Aspect Preview)
        val aspectRatio = if (draftLayout.orientation == LayoutOrientation.LANDSCAPE) 16f / 9f else 9f / 14f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, DrivePadColors.BorderSubtle, RoundedCornerShape(16.dp))
        ) {
            if (isPreviewMode) {
                InteractiveControllerCanvas(
                    layout = draftLayout,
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
                    onInputChanged = { viewModel.notifyInputChanged() }
                )
            } else {
                EditorDragCanvas(
                    layout = draftLayout,
                    selectedControlId = selectedControlId,
                    snapToGrid = snapToGrid,
                    isInteracting = isCanvasInteracting,
                    onInteractingChanged = { interacting ->
                        isCanvasInteracting = interacting
                        if (!interacting) {
                            flushPendingSaveNow()
                        }
                    },
                    onSelectControl = { selectedControlId = it },
                    onUpdateControl = { updated -> updateControl(updated, immediateSave = false) }
                )
            }
        }

        // Selected Control Inspector (keyed by control id so pickers & fields never hold stale state across selections)
        if (selectedControl != null && !isPreviewMode) {
            key(selectedControl.id) {
                val ctrlId = selectedControl.id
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
                            var nextSelected: String? = null
                            mutateDraft(immediateSave = true) { cur ->
                                val remaining = cur.controls.filterNot { it.id == ctrlId }
                                nextSelected = remaining.firstOrNull()?.id
                                cur.copy(controls = remaining)
                            }
                            selectedControlId = nextSelected
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete Control", tint = DrivePadColors.AccentRed)
                        }
                    }

                    OutlinedTextField(
                        value = selectedControl.label,
                        onValueChange = { newLabel -> mutateControl(ctrlId) { it.copy(label = newLabel) } },
                        label = { Text("Control Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(8.dp))

                    EditorSliderWithNudge(
                        label = "Width (${(selectedControl.width * 100f).roundToInt()}%)",
                        value = selectedControl.width,
                        range = 0.05f..0.75f,
                        step = 0.01f,
                        onChange = { w -> mutateControl(ctrlId) { it.copy(width = w) } },
                        onFinish = { flushPendingSaveNow() }
                    )
                    EditorSliderWithNudge(
                        label = "Height (${(selectedControl.height * 100f).roundToInt()}%)",
                        value = selectedControl.height,
                        range = 0.06f..0.90f,
                        step = 0.01f,
                        onChange = { h -> mutateControl(ctrlId) { it.copy(height = h) } },
                        onFinish = { flushPendingSaveNow() }
                    )
                    EditorSlider(
                        label = "Rotation (${selectedControl.rotationDegrees.roundToInt()}°)",
                        value = selectedControl.rotationDegrees,
                        range = -180f..180f,
                        onChange = { deg -> mutateControl(ctrlId) { it.copy(rotationDegrees = deg) } },
                        onFinish = { flushPendingSaveNow() }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(0f, -90f, 90f, 180f).forEach { deg ->
                            FilterChip(
                                selected = abs(selectedControl.rotationDegrees - deg) < 1f,
                                onClick = { mutateControl(ctrlId, immediateSave = true) { it.copy(rotationDegrees = deg) } },
                                label = { Text("${deg.roundToInt()}°", fontSize = 11.sp) }
                            )
                        }
                        OutlinedButton(onClick = {
                            mutateControl(ctrlId, immediateSave = true) { cur ->
                                cur.copy(
                                    width = cur.height.coerceIn(0.05f, 0.75f),
                                    height = cur.width.coerceIn(0.06f, 0.90f),
                                    rotationDegrees = 0f
                                )
                            }
                        }) {
                            Text("Swap W ↔ H", fontSize = 11.sp)
                        }
                    }
                    EditorSlider(
                        label = "Opacity (${(selectedControl.opacity * 100).roundToInt()}%)",
                        value = selectedControl.opacity,
                        range = 0.25f..1.0f,
                        onChange = { op -> mutateControl(ctrlId) { it.copy(opacity = op) } },
                        onFinish = { flushPendingSaveNow() }
                    )
                    EditorSlider(
                        label = "Corner Radius (${selectedControl.cornerRadiusDp.roundToInt()} dp)",
                        value = selectedControl.cornerRadiusDp,
                        range = 0f..64f,
                        onChange = { cr -> mutateControl(ctrlId) { it.copy(cornerRadiusDp = cr) } },
                        onFinish = { flushPendingSaveNow() }
                    )
                    EditorSlider(
                        label = "Grid Spacing (${(draftLayout.gridSpacingNormalized * 100).roundToInt()}%)",
                        value = draftLayout.gridSpacingNormalized,
                        range = 0.01f..0.08f,
                        onChange = { gs -> mutateDraft { it.copy(gridSpacingNormalized = gs) } },
                        onFinish = { flushPendingSaveNow() }
                    )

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
                                    .clickable {
                                        mutateControl(ctrlId, immediateSave = true) { it.copy(accentColorHex = hex) }
                                    }
                            )
                        }
                    }

                    if (selectedControl.type == ControlType.BUTTON) {
                        Spacer(Modifier.height(10.dp))
                        ButtonBindingPicker(
                            selected = selectedControl.primaryButton,
                            onSelected = { btn ->
                                mutateControl(ctrlId, immediateSave = true) { cur ->
                                    val autoLabel = if (cur.label == "BTN" || cur.label == cur.primaryButton?.displayName) {
                                        btn.displayName.substringBefore(" /").take(12).uppercase()
                                    } else {
                                        cur.label
                                    }
                                    cur.copy(primaryButton = btn, label = autoLabel)
                                }
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Toggle Switch Mode (Indicators / Lights / Cruise)", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
                            Switch(
                                checked = selectedControl.toggleMode,
                                onCheckedChange = { tm -> mutateControl(ctrlId, immediateSave = true) { it.copy(toggleMode = tm) } }
                            )
                        }
                    }

                    if (selectedControl.type == ControlType.STEERING_WHEEL) {
                        Spacer(Modifier.height(10.dp))
                        SteeringConfigEditor(
                            control = selectedControl,
                            onUpdate = { updated, immediate -> mutateControl(ctrlId, immediateSave = immediate) { updated } },
                            onFinish = { flushPendingSaveNow() }
                        )
                    }

                    if (selectedControl.type == ControlType.SLIDER || selectedControl.type == ControlType.TRIGGER) {
                        Spacer(Modifier.height(8.dp))
                        AxisBindingPicker(
                            title = "Output Axis",
                            selected = selectedControl.axisY ?: selectedControl.axisX,
                            onSelected = { ax -> mutateControl(ctrlId, immediateSave = true) { it.copy(axisY = ax) } }
                        )
                    }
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
    isInteracting: Boolean,
    onInteractingChanged: (Boolean) -> Unit,
    onSelectControl: (String) -> Unit,
    onUpdateControl: (ControlElement) -> Unit
) {
    val density = LocalDensity.current
    val gridStep = layout.gridSpacingNormalized.coerceAtLeast(0.01f)
    val selected = layout.controls.firstOrNull { it.id == selectedControlId }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DrivePadColors.BgPrimary)
    ) {
        val wPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val hPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        val currentSnap by rememberUpdatedState(snapToGrid)
        val currentGridStep by rememberUpdatedState(gridStep)
        val currentCanvasW by rememberUpdatedState(wPx)
        val currentCanvasH by rememberUpdatedState(hPx)

        // Background Grid + Center Alignment Guides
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

            if (isInteracting && selected != null) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                if (abs(selected.x - 0.5f) < 0.015f) {
                    drawLine(
                        color = DrivePadColors.AccentCyan.copy(alpha = 0.55f),
                        start = Offset(size.width / 2f, 0f),
                        end = Offset(size.width / 2f, size.height),
                        strokeWidth = 2f,
                        pathEffect = dash
                    )
                }
                if (abs(selected.y - 0.5f) < 0.015f) {
                    drawLine(
                        color = DrivePadColors.AccentCyan.copy(alpha = 0.55f),
                        start = Offset(0f, size.height / 2f),
                        end = Offset(size.width, size.height / 2f),
                        strokeWidth = 2f,
                        pathEffect = dash
                    )
                }
            }
        }

        // Control Items
        layout.controls.forEach { control ->
            key(control.id) {
                val latestControl by rememberUpdatedState(control)
                val cw = (control.width * wPx).coerceAtLeast(36f)
                val ch = (control.height * hPx).coerceAtLeast(32f)
                val left = (control.x * wPx - cw / 2f).roundToInt()
                val top = (control.y * hPx - ch / 2f).roundToInt()
                val isSelected = control.id == selectedControlId

                val isRound = control.type == ControlType.STEERING_WHEEL || control.type == ControlType.ANALOG_STICK
                val shape = if (isRound) CircleShape else RoundedCornerShape(control.cornerRadiusDp.dp)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(left, top) }
                        .size(with(density) { cw.toDp() }, with(density) { ch.toDp() })
                        .rotate(control.rotationDegrees)
                        .alpha(control.opacity)
                        .clip(shape)
                        .background(Color(control.colorHex))
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) DrivePadColors.AccentAmber else Color(control.accentColorHex).copy(alpha = 0.65f),
                            shape = shape
                        )
                        .pointerInput(control.id) {
                            detectTapGestures(onTap = { onSelectControl(latestControl.id) })
                        }
                        .pointerInput(control.id) {
                            var rawX = 0f
                            var rawY = 0f
                            detectDragGestures(
                                onDragStart = {
                                    onInteractingChanged(true)
                                    onSelectControl(latestControl.id)
                                    rawX = latestControl.x
                                    rawY = latestControl.y
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    // Convert dragAmount from rotated control space back into canvas space
                                    val rad = Math.toRadians(latestControl.rotationDegrees.toDouble())
                                    val cosA = cos(rad).toFloat()
                                    val sinA = sin(rad).toFloat()
                                    val canvasDx = dragAmount.x * cosA - dragAmount.y * sinA
                                    val canvasDy = dragAmount.x * sinA + dragAmount.y * cosA

                                    rawX = (rawX + canvasDx / currentCanvasW).coerceIn(0.04f, 0.96f)
                                    rawY = (rawY + canvasDy / currentCanvasH).coerceIn(0.05f, 0.95f)
                                    // Always move smoothly at 60-120fps during drag; snap on release if enabled
                                    onUpdateControl(latestControl.copy(x = rawX, y = rawY))
                                },
                                onDragEnd = {
                                    if (currentSnap) {
                                        val step = currentGridStep
                                        val nx = ((rawX / step).roundToInt() * step).coerceIn(0.04f, 0.96f)
                                        val ny = ((rawY / step).roundToInt() * step).coerceIn(0.05f, 0.95f)
                                        onUpdateControl(latestControl.copy(x = nx, y = ny))
                                    }
                                    onInteractingChanged(false)
                                },
                                onDragCancel = { onInteractingChanged(false) }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = control.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = DrivePadColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        // Direct On-Canvas Resize Handles aligned with the selected control's rotation
        if (selected != null) {
            key("handles_${selected.id}") {
                val latestSelected by rememberUpdatedState(selected)
                val sw = (selected.width * wPx).coerceAtLeast(36f)
                val sh = (selected.height * hPx).coerceAtLeast(32f)
                val cxPx = selected.x * wPx
                val cyPx = selected.y * hPx
                val handleSizePx = with(density) { 22.dp.toPx() }
                val rad = Math.toRadians(selected.rotationDegrees.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()

                fun rotatedPoint(localX: Float, localY: Float): Pair<Int, Int> {
                    val rx = cxPx + localX * cosA - localY * sinA
                    val ry = cyPx + localX * sinA + localY * cosA
                    return rx.roundToInt() to ry.roundToInt()
                }

                val rightPos = rotatedPoint(sw / 2f, 0f)
                val bottomPos = rotatedPoint(0f, sh / 2f)
                val cornerPos = rotatedPoint(sw / 2f, sh / 2f)

                // Right-edge Width Resize Handle
                ResizeHandle(
                    keyId = "rw_${selected.id}",
                    centerX = rightPos.first,
                    centerY = rightPos.second,
                    handleSizePx = handleSizePx,
                    onStart = { onInteractingChanged(true) },
                    onEnd = { onInteractingChanged(false) },
                    onDelta = { dx, dy ->
                        val cur = latestSelected
                        val r = Math.toRadians(cur.rotationDegrees.toDouble())
                        val c = cos(r).toFloat()
                        val s = sin(r).toFloat()
                        val localDx = dx * c + dy * s
                        val newW = (cur.width + localDx / currentCanvasW).coerceIn(0.05f, 0.75f)
                        val actualDw = newW - cur.width
                        val newX = (cur.x + (actualDw * c) / 2f).coerceIn(0.04f, 0.96f)
                        val newY = (cur.y + (actualDw * s) / 2f).coerceIn(0.05f, 0.95f)
                        onUpdateControl(cur.copy(width = newW, x = newX, y = newY))
                    }
                )

                // Bottom-edge Height Resize Handle
                ResizeHandle(
                    keyId = "bh_${selected.id}",
                    centerX = bottomPos.first,
                    centerY = bottomPos.second,
                    handleSizePx = handleSizePx,
                    onStart = { onInteractingChanged(true) },
                    onEnd = { onInteractingChanged(false) },
                    onDelta = { dx, dy ->
                        val cur = latestSelected
                        val r = Math.toRadians(cur.rotationDegrees.toDouble())
                        val c = cos(r).toFloat()
                        val s = sin(r).toFloat()
                        val localDy = -dx * s + dy * c
                        val newH = (cur.height + localDy / currentCanvasH).coerceIn(0.06f, 0.90f)
                        val actualDh = newH - cur.height
                        val newX = (cur.x - (actualDh * s) / 2f).coerceIn(0.04f, 0.96f)
                        val newY = (cur.y + (actualDh * c) / 2f).coerceIn(0.05f, 0.95f)
                        onUpdateControl(cur.copy(height = newH, x = newX, y = newY))
                    }
                )

                // Bottom-Right Corner Resize Handle (Width + Height)
                ResizeHandle(
                    keyId = "br_${selected.id}",
                    centerX = cornerPos.first,
                    centerY = cornerPos.second,
                    handleSizePx = handleSizePx,
                    accent = DrivePadColors.AccentCyan,
                    onStart = { onInteractingChanged(true) },
                    onEnd = { onInteractingChanged(false) },
                    onDelta = { dx, dy ->
                        val cur = latestSelected
                        val r = Math.toRadians(cur.rotationDegrees.toDouble())
                        val c = cos(r).toFloat()
                        val s = sin(r).toFloat()
                        val localDx = dx * c + dy * s
                        val localDy = -dx * s + dy * c
                        val newW = (cur.width + localDx / currentCanvasW).coerceIn(0.05f, 0.75f)
                        val newH = (cur.height + localDy / currentCanvasH).coerceIn(0.06f, 0.90f)
                        val dw = newW - cur.width
                        val dh = newH - cur.height
                        val newX = (cur.x + (dw * c - dh * s) / 2f).coerceIn(0.04f, 0.96f)
                        val newY = (cur.y + (dw * s + dh * c) / 2f).coerceIn(0.05f, 0.95f)
                        onUpdateControl(cur.copy(width = newW, height = newH, x = newX, y = newY))
                    }
                )
            }
        }

        // Live Coordinate / Size HUD while interacting
        if (selected != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xCC0E1118))
                    .border(1.dp, DrivePadColors.BorderSubtle, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${selected.label}  X:${(selected.x * 100).roundToInt()}% Y:${(selected.y * 100).roundToInt()}%  W:${(selected.width * 100).roundToInt()}% H:${(selected.height * 100).roundToInt()}%",
                    fontSize = 10.sp,
                    color = DrivePadColors.AccentCyan,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ResizeHandle(
    keyId: String,
    centerX: Int,
    centerY: Int,
    handleSizePx: Float,
    accent: Color = DrivePadColors.AccentAmber,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    onDelta: (dx: Float, dy: Float) -> Unit
) {
    val latestOnDelta by rememberUpdatedState(onDelta)
    val half = (handleSizePx / 2f).roundToInt()
    Box(
        modifier = Modifier
            .offset { IntOffset(centerX - half, centerY - half) }
            .size(22.dp)
            .pointerInput(keyId) {
                detectDragGestures(
                    onDragStart = { onStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        latestOnDelta(dragAmount.x, dragAmount.y)
                    },
                    onDragEnd = { onEnd() },
                    onDragCancel = { onEnd() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(accent)
                .border(1.5.dp, Color(0xFF0E1118), CircleShape)
        )
    }
}

@Composable
private fun SteeringConfigEditor(
    control: ControlElement,
    onUpdate: (ControlElement, immediate: Boolean) -> Unit,
    onFinish: () -> Unit
) {
    val cfg = control.steeringConfig
    Text("Steering Wheel Tuning", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DrivePadColors.AccentAmber)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SteeringMode.entries.forEach { mode ->
            FilterChip(
                selected = cfg.mode == mode,
                onClick = { onUpdate(control.copy(steeringConfig = cfg.copy(mode = mode)), true) },
                label = { Text(mode.label) }
            )
        }
    }

    EditorSlider("Max Rotation: ${cfg.maxRotationDegrees.roundToInt()}°", cfg.maxRotationDegrees, 90f..900f,
        onChange = { onUpdate(control.copy(steeringConfig = cfg.copy(maxRotationDegrees = it)), false) },
        onFinish = onFinish
    )
    EditorSlider("Sensitivity: ${String.format("%.2f", cfg.sensitivity)}", cfg.sensitivity, 0.4f..2.5f,
        onChange = { onUpdate(control.copy(steeringConfig = cfg.copy(sensitivity = it)), false) },
        onFinish = onFinish
    )
    EditorSlider("Dead Zone: ${String.format("%.2f", cfg.deadZone)}", cfg.deadZone, 0f..0.2f,
        onChange = { onUpdate(control.copy(steeringConfig = cfg.copy(deadZone = it)), false) },
        onFinish = onFinish
    )

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ResponseCurve.entries.forEach { curve ->
            FilterChip(
                selected = cfg.responseCurve == curve,
                onClick = { onUpdate(control.copy(steeringConfig = cfg.copy(responseCurve = curve)), true) },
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
            onCheckedChange = { onUpdate(control.copy(steeringConfig = cfg.copy(returnToCenterEnabled = it)), true) }
        )
    }

    if (cfg.returnToCenterEnabled) {
        EditorSlider("Centering Speed: ${String.format("%.1f", cfg.returnToCenterSpeed)}", cfg.returnToCenterSpeed, 0.8f..6.0f,
            onChange = { onUpdate(control.copy(steeringConfig = cfg.copy(returnToCenterSpeed = it)), false) },
            onFinish = onFinish
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Gyroscope Steering", fontSize = 12.sp, color = DrivePadColors.TextSecondary)
        Switch(
            checked = cfg.gyroSteeringEnabled,
            onCheckedChange = { onUpdate(control.copy(steeringConfig = cfg.copy(gyroSteeringEnabled = it)), true) }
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
private fun EditorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit = {}
) {
    Column {
        Text(label, fontSize = 12.sp, color = DrivePadColors.TextSecondary)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = range
        )
    }
}

@Composable
private fun EditorSliderWithNudge(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 12.sp, color = DrivePadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        onChange((value - step).coerceIn(range.start, range.endInclusive))
                        onFinish()
                    },
                    modifier = Modifier.height(28.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("-", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        onChange((value + step).coerceIn(range.start, range.endInclusive))
                        onFinish()
                    },
                    modifier = Modifier.height(28.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("+", fontWeight = FontWeight.Bold)
                }
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = range
        )
    }
}

private fun createDefaultControl(type: ControlType, existingCount: Int = 0): ControlElement {
    val id = "ctrl_${UUID.randomUUID().toString().take(8)}"
    val ox = ((existingCount % 3) - 1) * 0.08f
    val oy = (((existingCount / 3) % 3) - 1) * 0.08f
    val cx = (0.5f + ox).coerceIn(0.15f, 0.85f)
    val cy = (0.5f + oy).coerceIn(0.18f, 0.82f)
    return when (type) {
        ControlType.BUTTON -> ControlElement(
            id = id, type = type, label = "BTN", x = cx, y = cy, width = 0.11f, height = 0.14f,
            primaryButton = DrivePadButton.CUSTOM_1
        )
        ControlType.ANALOG_STICK -> ControlElement(
            id = id, type = type, label = "STICK", x = cx, y = cy, width = 0.20f, height = 0.34f,
            cornerRadiusDp = 999f, axisX = DrivePadAxis.LEFT_STICK_X, axisY = DrivePadAxis.LEFT_STICK_Y
        )
        ControlType.DPAD -> ControlElement(
            id = id, type = type, label = "D-PAD", x = cx, y = cy, width = 0.18f, height = 0.30f
        )
        ControlType.SLIDER -> ControlElement(
            id = id, type = type, label = "PEDAL", x = cx, y = cy, width = 0.10f, height = 0.50f,
            axisY = DrivePadAxis.ACCELERATOR
        )
        ControlType.TRIGGER -> ControlElement(
            id = id, type = type, label = "TRIG", x = cx, y = cy, width = 0.14f, height = 0.16f,
            axisY = DrivePadAxis.RIGHT_TRIGGER
        )
        ControlType.STEERING_WHEEL -> ControlElement(
            id = id, type = type, label = "WHEEL", x = 0.30f, y = 0.55f, width = 0.32f, height = 0.60f,
            cornerRadiusDp = 999f, axisX = DrivePadAxis.STEERING
        )
        ControlType.TOUCH_AREA -> ControlElement(
            id = id, type = type, label = "TOUCHPAD", x = cx, y = cy, width = 0.26f, height = 0.36f,
            axisX = DrivePadAxis.RIGHT_STICK_X, axisY = DrivePadAxis.RIGHT_STICK_Y
        )
    }
}
