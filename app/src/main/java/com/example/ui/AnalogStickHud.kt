package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.hypot

/**
 * Minimal, pointer-isolated virtual analog stick positioned at the bottom-left.
 * Consumes only its active pointer ID so the other thumb can smoothly pan the camera.
 */
@Composable
fun AnalogStickHud(
    modifier: Modifier = Modifier,
    sizeDp: Dp = 128.dp,
    onMove: (x: Float, y: Float) -> Unit,
) {
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { (sizeDp * 0.36f).toPx() }
    val deadzone = 0.08f
    val description = stringResource(R.string.analog_stick_description)

    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(sizeDp)
            .testTag("analog_stick_hud")
            .semantics { contentDescription = description }
            .pointerInput(maxRadiusPx) {
                awaitPointerEventScope {
                    var activePointerId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val changes = event.changes

                        if (activePointerId == null) {
                            val down = changes.firstOrNull { it.pressed && !it.previousPressed }
                            if (down != null) {
                                activePointerId = down.id
                                isPressed = true
                                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                                val delta = down.position - center
                                val dist = hypot(delta.x, delta.y)
                                val clamped = if (dist > maxRadiusPx && dist > 0.001f) {
                                    delta * (maxRadiusPx / dist)
                                } else {
                                    delta
                                }
                                knobOffset = clamped
                                val nx = (clamped.x / maxRadiusPx).coerceIn(-1f, 1f)
                                val ny = (-clamped.y / maxRadiusPx).coerceIn(-1f, 1f)
                                val mag = hypot(nx, ny)
                                if (mag > deadzone) {
                                    onMove(nx, ny)
                                } else {
                                    onMove(0f, 0f)
                                }
                                down.consume()
                            }
                        } else {
                            val activeChange = changes.firstOrNull { it.id == activePointerId }
                            if (activeChange == null || !activeChange.pressed) {
                                activeChange?.consume()
                                activePointerId = null
                                isPressed = false
                                knobOffset = Offset.Zero
                                onMove(0f, 0f)
                            } else {
                                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                                val delta = activeChange.position - center
                                val dist = hypot(delta.x, delta.y)
                                val clamped = if (dist > maxRadiusPx && dist > 0.001f) {
                                    delta * (maxRadiusPx / dist)
                                } else {
                                    delta
                                }
                                knobOffset = clamped
                                val nx = (clamped.x / maxRadiusPx).coerceIn(-1f, 1f)
                                val ny = (-clamped.y / maxRadiusPx).coerceIn(-1f, 1f)
                                val mag = hypot(nx, ny)
                                if (mag > deadzone) {
                                    onMove(nx, ny)
                                } else {
                                    onMove(0f, 0f)
                                }
                                activeChange.consume()
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val baseRadius = size.minDimension * 0.39f
            val knobRadius = size.minDimension * 0.165f
            val ringAlpha = if (isPressed) 0.42f else 0.24f
            val fillAlpha = if (isPressed) 0.16f else 0.09f

            // Outer subtle ring
            drawCircle(
                color = Color.White.copy(alpha = fillAlpha),
                radius = baseRadius,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = ringAlpha),
                radius = baseRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )

            // Inner thumb nub
            val knobCenter = center + knobOffset
            drawCircle(
                color = Color.White.copy(alpha = if (isPressed) 0.78f else 0.54f),
                radius = knobRadius,
                center = knobCenter,
            )
            drawCircle(
                color = Color(0xFF1A759F).copy(alpha = if (isPressed) 0.45f else 0.25f),
                radius = knobRadius * 0.52f,
                center = knobCenter,
            )
        }
    }
}
