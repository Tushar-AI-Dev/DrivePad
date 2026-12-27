package com.drivepad.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivepad.app.domain.model.ControlElement
import com.drivepad.app.domain.model.ControlType
import com.drivepad.app.domain.model.ControllerLayout
import com.drivepad.app.domain.model.SteeringMode
import com.drivepad.app.input.AnalogStickEngine
import com.drivepad.app.input.GyroscopeSteeringSensor
import com.drivepad.app.input.HapticFeedbackController
import com.drivepad.app.input.LiveControllerStateAccumulator
import com.drivepad.app.input.PedalEngine
import com.drivepad.app.input.SteeringWheelEngine
import com.drivepad.app.protocol.DrivePadAxis
import com.drivepad.app.ui.theme.DrivePadColors
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Renders any [ControllerLayout] responsively using normalized coordinates with fully isolated
 * multi-touch pointer tracking per control.
 */
@Composable
fun InteractiveControllerCanvas(
    layout: ControllerLayout,
    accumulator: LiveControllerStateAccumulator,
    gyroSensor: GyroscopeSteeringSensor,
    haptics: HapticFeedbackController,
    hapticsEnabled: Boolean,
    isPreviewOnly: Boolean = false,
    steeringSensitivity: Float = 1.0f,
    steeringDeadZone: Float = 0.02f,
    gyroSensitivity: Float = 1.25f,
    stickSensitivity: Float = 1.25f,
    stickDeadZone: Float = 0.05f,
    touchpadSensitivity: Float = 1.15f,
    onFlagsChanged: (steeringActive: Boolean, gyroActive: Boolean) -> Unit = { _, _ -> },
    onTouchpadActivityChanged: (Boolean) -> Unit = {},
    onInputChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF141A26), DrivePadColors.BgPrimary),
                    radius = 1600f
                )
            )
    ) {
        val canvasWidthPx = with(density) { maxWidth.toPx() }
        val canvasHeightPx = with(density) { maxHeight.toPx() }

        layout.controls.forEach { control ->
            val wPx = (control.width * canvasWidthPx).coerceAtLeast(48f)
            val hPx = (control.height * canvasHeightPx).coerceAtLeast(44f)
            val leftPx = (control.x * canvasWidthPx - wPx / 2f).roundToInt()
            val topPx = (control.y * canvasHeightPx - hPx / 2f).roundToInt()

            val wDp = with(density) { wPx.toDp() }
            val hDp = with(density) { hPx.toDp() }

            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, topPx) }
                    .size(wDp, hDp)
                    .rotate(control.rotationDegrees)
                    .alpha(control.opacity)
            ) {
                when (control.type) {
                    ControlType.STEERING_WHEEL -> SteeringWheelControl(
                        control = control,
                        accumulator = accumulator,
                        gyroSensor = gyroSensor,
                        haptics = haptics,
                        hapticsEnabled = hapticsEnabled,
                        isPreviewOnly = isPreviewOnly,
                        steeringSensitivity = steeringSensitivity,
                        steeringDeadZone = steeringDeadZone,
                        gyroSensitivity = gyroSensitivity,
                        onFlagsChanged = onFlagsChanged,
                        onInputChanged = onInputChanged
                    )
                    ControlType.SLIDER, ControlType.TRIGGER -> AnalogPedalOrTriggerControl(
                        control = control,
                        accumulator = accumulator,
                        haptics = haptics,
                        hapticsEnabled = hapticsEnabled,
                        isPreviewOnly = isPreviewOnly,
                        onInputChanged = onInputChanged
                    )
                    ControlType.ANALOG_STICK -> AnalogStickControl(
                        control = control,
                        accumulator = accumulator,
                        stickSensitivity = stickSensitivity,
                        stickDeadZone = stickDeadZone,
                        isPreviewOnly = isPreviewOnly,
                        onInputChanged = onInputChanged
                    )
                    ControlType.DPAD -> DPadControl(
                        control = control,
                        accumulator = accumulator,
                        haptics = haptics,
                        hapticsEnabled = hapticsEnabled,
                        isPreviewOnly = isPreviewOnly,
                        onInputChanged = onInputChanged
                    )
                    ControlType.TOUCH_AREA -> TouchAreaControl(
                        control = control,
                        accumulator = accumulator,
                        touchpadSensitivity = touchpadSensitivity,
                        isPreviewOnly = isPreviewOnly,
                        onTouchpadActivityChanged = onTouchpadActivityChanged,
                        onInputChanged = onInputChanged
                    )
                    ControlType.BUTTON -> GamepadButtonControl(
                        control = control,
                        accumulator = accumulator,
                        haptics = haptics,
                        hapticsEnabled = hapticsEnabled,
                        isPreviewOnly = isPreviewOnly,
                        onInputChanged = onInputChanged
                    )
                }
            }
        }
    }
}

@Composable
private fun SteeringWheelControl(
    control: ControlElement,
    accumulator: LiveControllerStateAccumulator,
    gyroSensor: GyroscopeSteeringSensor,
    haptics: HapticFeedbackController,
    hapticsEnabled: Boolean,
    isPreviewOnly: Boolean,
    steeringSensitivity: Float = 1.0f,
    steeringDeadZone: Float = 0.02f,
    gyroSensitivity: Float = 1.25f,
    onFlagsChanged: (Boolean, Boolean) -> Unit,
    onInputChanged: () -> Unit
) {
    val effectiveConfig = remember(control.steeringConfig, steeringSensitivity, steeringDeadZone, gyroSensitivity) {
        control.steeringConfig.copy(
            sensitivity = (control.steeringConfig.sensitivity * steeringSensitivity).coerceIn(0.25f, 3.0f),
            deadZone = maxOf(control.steeringConfig.deadZone, steeringDeadZone).coerceIn(0f, 0.25f),
            gyroSensitivity = gyroSensitivity.coerceIn(0.4f, 2.5f)
        )
    }
    val engine = remember(control.id) { SteeringWheelEngine(effectiveConfig) }
    var wheelAngleDeg by remember(control.id) { mutableFloatStateOf(0f) }
    var normalizedOut by remember(control.id) { mutableFloatStateOf(0f) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var wasNearCenter by remember { mutableStateOf(true) }

    LaunchedEffect(effectiveConfig) {
        engine.updateConfig(effectiveConfig)
        onFlagsChanged(true, effectiveConfig.gyroSteeringEnabled)
    }

    DisposableEffect(control.steeringConfig.gyroSteeringEnabled, isPreviewOnly) {
        if (!isPreviewOnly && control.steeringConfig.gyroSteeringEnabled) {
            gyroSensor.start()
        }
        onDispose {
            if (control.steeringConfig.gyroSteeringEnabled) {
                gyroSensor.stop()
            }
        }
    }

    LaunchedEffect(control.id, isPreviewOnly) {
        if (isPreviewOnly) return@LaunchedEffect
        var lastNs = System.nanoTime()
        while (true) {
            delay(8L) // ~120 Hz physics & smoothing loop
            val nowNs = System.nanoTime()
            val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastNs = nowNs

            if (control.steeringConfig.gyroSteeringEnabled) {
                engine.updateGyroRollRadians(gyroSensor.currentRollRadians)
            }
            val value = engine.step(dt)
            val deg = engine.currentWheelDegrees
            if (abs(deg - wheelAngleDeg) > 0.04f || (deg == 0f && wheelAngleDeg != 0f)) {
                wheelAngleDeg = deg
            }
            if (abs(value - normalizedOut) > 0.002f || (value == 0f && normalizedOut != 0f)) {
                normalizedOut = value
            }

            val nearCenter = abs(deg) < 4f
            if (!wasNearCenter && nearCenter && activePointerId != null) {
                haptics.tick(hapticsEnabled)
            }
            wasNearCenter = nearCenter

            val axis = control.axisX ?: DrivePadAxis.STEERING
            accumulator.setControlAxes(control.id, mapOf(axis to value))
        }
    }

    val accent = Color(control.accentColorHex)
    val base = Color(control.colorHex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { sizePx = it }
            .then(
                if (isPreviewOnly) Modifier else Modifier.pointerInput(control.id, control.steeringConfig) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val cx = sizePx.width / 2f
                            val cy = sizePx.height / 2f

                            if (activePointerId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                if (down != null) {
                                    activePointerId = down.id
                                    engine.onPointerDown(down.position.x - cx, down.position.y - cy)
                                    haptics.tick(hapticsEnabled)
                                    onInputChanged()
                                    down.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    activePointerId = null
                                    engine.onPointerUp()
                                    onInputChanged()
                                } else {
                                    engine.onPointerMove(tracked.position.x - cx, tracked.position.y - cy)
                                    tracked.consume()
                                }
                            }
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val diameter = minOf(size.width, size.height)
            val radius = diameter / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            val rimWidth = (radius * 0.17f).coerceIn(18f, 44f)

            // Outer ambient range ring
            drawCircle(
                color = accent.copy(alpha = 0.16f),
                radius = radius,
                center = center,
                style = Stroke(width = 4f)
            )

            // Active lock progress arc from 12 o'clock
            val sweepDeg = (normalizedOut * 180f).coerceIn(-180f, 180f)
            drawArc(
                color = accent.copy(alpha = 0.7f),
                startAngle = -90f,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(diameter, diameter),
                style = Stroke(width = 6f, cap = StrokeCap.Round)
            )

            rotate(degrees = wheelAngleDeg, pivot = center) {
                // Main wheel rim
                drawCircle(
                    color = base,
                    radius = radius - rimWidth * 0.6f,
                    center = center,
                    style = Stroke(width = rimWidth)
                )
                drawCircle(
                    color = accent.copy(alpha = 0.45f),
                    radius = radius - rimWidth * 0.1f,
                    center = center,
                    style = Stroke(width = 3f)
                )

                // 3 metallic spokes
                val spokeRadius = radius - rimWidth * 0.6f
                drawLine(
                    color = Color(0xFF2D3748),
                    start = Offset(center.x - spokeRadius, center.y),
                    end = Offset(center.x + spokeRadius, center.y),
                    strokeWidth = rimWidth * 0.55f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF2D3748),
                    start = center,
                    end = Offset(center.x, center.y + spokeRadius),
                    strokeWidth = rimWidth * 0.60f,
                    cap = StrokeCap.Round
                )

                // Top 12 o'clock center stripe
                drawLine(
                    color = DrivePadColors.AccentAmber,
                    start = Offset(center.x, center.y - radius + 2f),
                    end = Offset(center.x, center.y - radius + rimWidth + 4f),
                    strokeWidth = 10f,
                    cap = StrokeCap.Round
                )

                // Center hub
                drawCircle(
                    color = Color(0xFF10151E),
                    radius = radius * 0.28f,
                    center = center
                )
                drawCircle(
                    color = accent,
                    radius = radius * 0.28f,
                    center = center,
                    style = Stroke(width = 3.5f)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${wheelAngleDeg.roundToInt()}°",
                color = DrivePadColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = buildString {
                    append(if (control.steeringConfig.mode == SteeringMode.ABSOLUTE) "ABS" else "REL")
                    if (control.steeringConfig.gyroSteeringEnabled) append("+GYRO")
                },
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AnalogPedalOrTriggerControl(
    control: ControlElement,
    accumulator: LiveControllerStateAccumulator,
    haptics: HapticFeedbackController,
    hapticsEnabled: Boolean,
    isPreviewOnly: Boolean,
    onInputChanged: () -> Unit
) {
    var value by remember(control.id) { mutableFloatStateOf(0f) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val accent = Color(control.accentColorHex)
    val bg = Color(control.colorHex)
    val shape = RoundedCornerShape(control.cornerRadiusDp.dp)
    val axis = control.axisY ?: control.axisX ?: DrivePadAxis.ACCELERATOR
    val isTapClickTrigger = control.id == "tp_left_click" ||
        control.id == "tp_right_click" ||
        (control.type == ControlType.TRIGGER && control.label.contains("CLICK", ignoreCase = true))
    val isHorizontal = !isTapClickTrigger && sizePx.width > sizePx.height * 1.15f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(bg)
            .border(1.5.dp, if (value > 0.02f) accent else DrivePadColors.BorderSubtle, shape)
            .onSizeChanged { sizePx = it }
            .then(
                if (isPreviewOnly) Modifier else Modifier.pointerInput(control.id, isTapClickTrigger) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val horiz = !isTapClickTrigger && sizePx.width > sizePx.height * 1.15f
                            if (activePointerId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                if (down != null) {
                                    activePointerId = down.id
                                    val v = when {
                                        isTapClickTrigger -> 1.0f
                                        horiz -> PedalEngine.computeHorizontalTravel(down.position.x, sizePx.width.toFloat())
                                        else -> PedalEngine.computeTravel(down.position.y, sizePx.height.toFloat())
                                    }
                                    value = v
                                    accumulator.setControlAxes(control.id, mapOf(axis to v))
                                    haptics.tick(hapticsEnabled)
                                    onInputChanged()
                                    down.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    activePointerId = null
                                    value = 0f
                                    accumulator.setControlAxes(control.id, mapOf(axis to 0f))
                                    onInputChanged()
                                } else {
                                    val v = when {
                                        isTapClickTrigger -> 1.0f
                                        horiz -> PedalEngine.computeHorizontalTravel(tracked.position.x, sizePx.width.toFloat())
                                        else -> PedalEngine.computeTravel(tracked.position.y, sizePx.height.toFloat())
                                    }
                                    value = v
                                    accumulator.setControlAxes(control.id, mapOf(axis to v))
                                    tracked.consume()
                                }
                            }
                        }
                    }
                }
            )
    ) {
        if (isTapClickTrigger) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (value > 0.5f) accent.copy(alpha = 0.30f) else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = control.label,
                    color = if (value > 0.5f) DrivePadColors.TextPrimary else DrivePadColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (isHorizontal) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .background(
                        Brush.horizontalGradient(
                            listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.80f))
                        )
                    )
            )
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = control.label,
                    color = DrivePadColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${(value * 100f).roundToInt()}%",
                    color = DrivePadColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            // Live analog fill from bottom
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(value.coerceIn(0f, 1f))
                    .background(
                        Brush.verticalGradient(
                            listOf(accent.copy(alpha = 0.80f), accent.copy(alpha = 0.28f))
                        )
                    )
            )

            Column(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${(value * 100f).roundToInt()}%",
                    color = DrivePadColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = control.label,
                    color = DrivePadColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AnalogStickControl(
    control: ControlElement,
    accumulator: LiveControllerStateAccumulator,
    stickSensitivity: Float,
    stickDeadZone: Float,
    isPreviewOnly: Boolean,
    onInputChanged: () -> Unit
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    val curSens = androidx.compose.runtime.rememberUpdatedState(stickSensitivity)
    val curDz = androidx.compose.runtime.rememberUpdatedState(stickDeadZone)

    val accent = Color(control.accentColorHex)
    val bg = Color(control.colorHex)
    val axisX = control.axisX ?: DrivePadAxis.LEFT_STICK_X
    val axisY = control.axisY ?: DrivePadAxis.LEFT_STICK_Y

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(bg)
            .border(1.5.dp, accent.copy(alpha = 0.45f), CircleShape)
            .onSizeChanged { sizePx = it }
            .then(
                if (isPreviewOnly) Modifier else Modifier.pointerInput(control.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val cx = sizePx.width / 2f
                            val cy = sizePx.height / 2f
                            val maxR = minOf(cx, cy) * 0.68f

                            if (activePointerId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                if (down != null) {
                                    activePointerId = down.id
                                    val out = AnalogStickEngine.computeStick(
                                        down.position.x - cx,
                                        down.position.y - cy,
                                        maxR,
                                        deadZone = curDz.value,
                                        sensitivity = curSens.value
                                    )
                                    knobX = out.x
                                    knobY = out.y
                                    accumulator.setControlAxes(control.id, mapOf(axisX to out.x, axisY to out.y))
                                    onInputChanged()
                                    down.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    activePointerId = null
                                    knobX = 0f
                                    knobY = 0f
                                    accumulator.setControlAxes(control.id, mapOf(axisX to 0f, axisY to 0f))
                                    onInputChanged()
                                } else {
                                    val out = AnalogStickEngine.computeStick(
                                        tracked.position.x - cx,
                                        tracked.position.y - cy,
                                        maxR,
                                        deadZone = curDz.value,
                                        sensitivity = curSens.value
                                    )
                                    knobX = out.x
                                    knobY = out.y
                                    accumulator.setControlAxes(control.id, mapOf(axisX to out.x, axisY to out.y))
                                    tracked.consume()
                                }
                            }
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val travel = minOf(sizePx.width, sizePx.height) * 0.28f
        Box(
            modifier = Modifier
                .offset { IntOffset((knobX * travel).roundToInt(), (knobY * travel).roundToInt()) }
                .size(44.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.30f))
                .border(2.dp, accent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(control.label, color = DrivePadColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DPadControl(
    control: ControlElement,
    accumulator: LiveControllerStateAccumulator,
    haptics: HapticFeedbackController,
    hapticsEnabled: Boolean,
    isPreviewOnly: Boolean,
    onInputChanged: () -> Unit
) {
    var currentHat by remember { mutableIntStateOf(0x0F) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val accent = Color(control.accentColorHex)
    val bg = Color(control.colorHex)
    val shape = RoundedCornerShape(control.cornerRadiusDp.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(bg)
            .border(1.5.dp, if (currentHat != 0x0F) accent else DrivePadColors.BorderSubtle, shape)
            .onSizeChanged { sizePx = it }
            .then(
                if (isPreviewOnly) Modifier else Modifier.pointerInput(control.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val cx = sizePx.width / 2f
                            val cy = sizePx.height / 2f
                            val minR = minOf(cx, cy) * 0.22f

                            if (activePointerId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                if (down != null) {
                                    activePointerId = down.id
                                    val hat = AnalogStickEngine.computeDPadHat(down.position.x - cx, down.position.y - cy, minR)
                                    if (hat != currentHat) haptics.tick(hapticsEnabled)
                                    currentHat = hat
                                    accumulator.setDPadHat(hat)
                                    onInputChanged()
                                    down.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    activePointerId = null
                                    currentHat = 0x0F
                                    accumulator.setDPadHat(0x0F)
                                    onInputChanged()
                                } else {
                                    val hat = AnalogStickEngine.computeDPadHat(tracked.position.x - cx, tracked.position.y - cy, minR)
                                    if (hat != currentHat) {
                                        haptics.tick(hapticsEnabled)
                                        currentHat = hat
                                        accumulator.setDPadHat(hat)
                                        onInputChanged()
                                    }
                                    tracked.consume()
                                }
                            }
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = when (currentHat) {
                0 -> "▲"
                1 -> "◥"
                2 -> "▶"
                3 -> "◢"
                4 -> "▼"
                5 -> "◣"
                6 -> "◀"
                7 -> "◤"
                else -> "✚"
            },
            color = if (currentHat != 0x0F) accent else DrivePadColors.TextSecondary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private class TouchpadDeltaBuffer {
    private var pendingX = 0f
    private var pendingY = 0f

    @Synchronized
    fun add(dxDp: Float, dyDp: Float) {
        pendingX = (pendingX + dxDp).coerceIn(-100f, 100f)
        pendingY = (pendingY + dyDp).coerceIn(-100f, 100f)
    }

    @Synchronized
    fun drainStep(): Pair<Float, Float> {
        val sx = pendingX * 0.78f
        val sy = pendingY * 0.78f
        pendingX -= sx
        pendingY -= sy
        if (abs(pendingX) < 0.015f) pendingX = 0f
        if (abs(pendingY) < 0.015f) pendingY = 0f
        return sx to sy
    }

    @Synchronized
    fun clear() {
        pendingX = 0f
        pendingY = 0f
    }
}

@Composable
private fun TouchAreaControl(
    control: ControlElement,
    accumulator: LiveControllerStateAccumulator,
    touchpadSensitivity: Float,
    isPreviewOnly: Boolean,
    onTouchpadActivityChanged: (Boolean) -> Unit,
    onInputChanged: () -> Unit
) {
    var active by remember(control.id) { mutableStateOf(false) }
    var activePointerId by remember(control.id) { mutableStateOf<PointerId?>(null) }
    var lastPos by remember(control.id) { mutableStateOf(Offset.Zero) }
    var downTimeMs by remember(control.id) { mutableStateOf(0L) }
    var totalTravelDp by remember(control.id) { mutableFloatStateOf(0f) }
    var maxPointerCount by remember(control.id) { mutableIntStateOf(0) }
    val deltaBuffer = remember(control.id) { TouchpadDeltaBuffer() }
    val tapChannel = remember(control.id) { Channel<DrivePadAxis>(Channel.UNLIMITED) }
    val curSens = androidx.compose.runtime.rememberUpdatedState(touchpadSensitivity)
    val curActivityCb = androidx.compose.runtime.rememberUpdatedState(onTouchpadActivityChanged)
    val density = LocalDensity.current.density.coerceAtLeast(1f)

    val accent = Color(control.accentColorHex)
    val bg = Color(control.colorHex)
    val shape = RoundedCornerShape(control.cornerRadiusDp.dp)
    val axisX = control.axisX ?: DrivePadAxis.RIGHT_STICK_X
    val axisY = control.axisY ?: DrivePadAxis.RIGHT_STICK_Y

    DisposableEffect(control.id) {
        onDispose {
            tapChannel.close()
            accumulator.setControlAxes(control.id, emptyMap())
            accumulator.setControlAxes("${control.id}_tap", emptyMap())
            curActivityCb.value(false)
        }
    }

    // Sequentially emit crisp laptop-style tap clicks (even on rapid double-taps!)
    LaunchedEffect(control.id, isPreviewOnly) {
        if (isPreviewOnly) return@LaunchedEffect
        for (clickAxis in tapChannel) {
            curActivityCb.value(true)
            accumulator.setControlAxes("${control.id}_tap", mapOf(clickAxis to 1.0f))
            onInputChanged()
            delay(45L)
            accumulator.setControlAxes("${control.id}_tap", mapOf(clickAxis to 0.0f))
            onInputChanged()
            delay(30L)
            if (!active) {
                curActivityCb.value(false)
            }
        }
    }

    // Drain accumulated dp movement at 120 Hz so micro-glides never get dropped or deadzoned
    LaunchedEffect(control.id, isPreviewOnly) {
        if (isPreviewOnly) return@LaunchedEffect
        var wasZero = true
        while (true) {
            delay(8L)
            val sens = curSens.value.coerceIn(0.4f, 3.0f)
            val (drainX, drainY) = deltaBuffer.drainStep()

            fun mapDpStepToAxis(dpStep: Float): Float {
                val mag = abs(dpStep)
                if (mag < 0.015f) return 0f
                // Laptop trackpad curve: whisper-light 1px micro-precision + smooth acceleration
                val scaled = (0.16f * mag + 0.014f * mag * mag) * sens
                return (scaled.coerceIn(0.09f, 1.0f)) * kotlin.math.sign(dpStep)
            }

            val outX = mapDpStepToAxis(drainX)
            val outY = mapDpStepToAxis(drainY)
            if (outX != 0f || outY != 0f) {
                wasZero = false
                curActivityCb.value(true)
                accumulator.setControlAxes(control.id, mapOf(axisX to outX, axisY to outY))
                onInputChanged()
            } else if (!wasZero) {
                wasZero = true
                accumulator.setControlAxes(control.id, mapOf(axisX to 0f, axisY to 0f))
                onInputChanged()
                if (!active) {
                    curActivityCb.value(false)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(bg)
            .border(1.5.dp, if (active) accent else DrivePadColors.BorderSubtle, shape)
            .then(
                if (isPreviewOnly) Modifier else Modifier.pointerInput(control.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount > maxPointerCount) {
                                maxPointerCount = pressedCount
                            }

                            if (activePointerId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                if (down != null) {
                                    activePointerId = down.id
                                    active = true
                                    curActivityCb.value(true)
                                    lastPos = down.position
                                    downTimeMs = System.currentTimeMillis()
                                    totalTravelDp = 0f
                                    maxPointerCount = pressedCount.coerceAtLeast(1)
                                    down.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    val elapsed = System.currentTimeMillis() - downTimeMs
                                    if (elapsed < 240L && totalTravelDp < 12f) {
                                        val clickAxis = if (maxPointerCount >= 2) {
                                            DrivePadAxis.LEFT_TRIGGER
                                        } else {
                                            DrivePadAxis.RIGHT_TRIGGER
                                        }
                                        tapChannel.trySend(clickAxis)
                                    } else {
                                        curActivityCb.value(false)
                                    }
                                    activePointerId = null
                                    active = false
                                    maxPointerCount = 0
                                    deltaBuffer.clear()
                                    accumulator.setControlAxes(control.id, mapOf(axisX to 0f, axisY to 0f))
                                    onInputChanged()
                                } else {
                                    val dxDp = (tracked.position.x - lastPos.x) / density
                                    val dyDp = (tracked.position.y - lastPos.y) / density
                                    lastPos = tracked.position
                                    totalTravelDp += kotlin.math.hypot(dxDp.toDouble(), dyDp.toDouble()).toFloat()
                                    deltaBuffer.add(dxDp, dyDp)
                                    tracked.consume()
                                }
                            }
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
            Text(
                text = control.label,
                color = if (active) accent else DrivePadColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Drag to Move • Tap = Click • 2-Tap = Right Click",
                color = DrivePadColors.TextMuted,
                fontSize = 9.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun GamepadButtonControl(
    control: ControlElement,
    accumulator: LiveControllerStateAccumulator,
    haptics: HapticFeedbackController,
    hapticsEnabled: Boolean,
    isPreviewOnly: Boolean,
    onInputChanged: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    var toggled by remember(control.id) { mutableStateOf(accumulator.isToggled(control.id)) }
    var activePointerId by remember { mutableStateOf<PointerId?>(null) }

    val accent = Color(control.accentColorHex)
    val bg = Color(control.colorHex)
    val shape = RoundedCornerShape(control.cornerRadiusDp.dp)
    val isActiveVisual = pressed || (control.toggleMode && toggled)
    val mask = control.primaryButton?.bitMask ?: 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(if (isActiveVisual) accent.copy(alpha = 0.28f) else bg)
            .border(1.5.dp, if (isActiveVisual) accent else DrivePadColors.BorderSubtle, shape)
            .then(
                if (isPreviewOnly) Modifier else Modifier.pointerInput(control.id, control.toggleMode, mask) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (activePointerId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                if (down != null) {
                                    activePointerId = down.id
                                    pressed = true
                                    haptics.click(hapticsEnabled)
                                    if (control.toggleMode) {
                                        toggled = accumulator.toggleControlButton(control.id, mask)
                                    } else {
                                        accumulator.setControlButton(control.id, mask, true)
                                    }
                                    onInputChanged()
                                    down.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    activePointerId = null
                                    pressed = false
                                    if (!control.toggleMode) {
                                        accumulator.setControlButton(control.id, mask, false)
                                        onInputChanged()
                                    }
                                } else {
                                    tracked.consume()
                                }
                            }
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(3.dp)) {
            Text(
                text = control.label,
                color = if (isActiveVisual) DrivePadColors.TextPrimary else DrivePadColors.TextSecondary,
                fontSize = if (control.label.length > 8) 9.5.sp else 11.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (control.toggleMode) {
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (toggled) accent else DrivePadColors.TextMuted.copy(alpha = 0.4f))
                )
            }
        }
    }
}
