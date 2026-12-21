/*
 * Adapted from InteractiveHighlight.kt and DragGestureInspector.kt in Kyant's AndroidLiquidGlass
 * catalog app, version 2.0.1 (https://github.com/Kyant0/AndroidLiquidGlass), which is licensed
 * under the Apache License, Version 2.0 (http://www.apache.org/licenses/LICENSE-2.0).
 * Changed for Koel: the glow takes a colour, stretch() is added, and the comments are Koel's.
 */
package com.koel.app.ui.navbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.backdrop.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Makes a surface feel soft under the finger. While it is pressed it lights up in [color] around
 * the finger, and [stretch] swells it a little and lets it lean after a drag, like a rubber band.
 * It only watches the touches: the taps still reach what is inside.
 */
class InteractiveHighlight(
    private val animationScope: CoroutineScope,
    private val color: Color,
) {
    private val pressSpec = spring(0.5f, 300f, 0.001f)
    private val positionSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val press = Animatable(0f, 0.001f)
    private val position = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var start = Offset.Zero

    /** 0 at rest, 1 while pressed. */
    val pressProgress: Float get() = press.value

    /** How far the finger has dragged from where it went down. */
    val offset: Offset get() = position.value - start

    /** A soft spot of light under the finger (Android 13 and later; a plain wash before). */
    private val shader = if (isRuntimeShaderSupported()) {
        RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}"""
        )
    } else {
        null
    }

    val modifier: Modifier = Modifier.drawWithContent {
        val progress = press.value
        if (progress > 0f) {
            if (shader != null) {
                drawRect(color.copy(alpha = color.alpha * 0.08f * progress), blendMode = BlendMode.Plus)
                shader.apply {
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("color", color.copy(alpha = color.alpha * 0.15f * progress))
                    setFloatUniform("radius", size.minDimension * 1.5f)
                    setFloatUniform(
                        "position",
                        position.value.x.fastCoerceIn(0f, size.width),
                        position.value.y.fastCoerceIn(0f, size.height),
                    )
                }
                drawRect(ShaderBrush(shader.asComposeShader()), blendMode = BlendMode.Plus)
            } else {
                drawRect(color.copy(alpha = color.alpha * 0.25f * progress), blendMode = BlendMode.Plus)
            }
        }
        drawContent()
    }

    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures(
            onDragStart = { down ->
                start = down.position
                animationScope.launch {
                    launch { press.animateTo(1f, pressSpec) }
                    launch { position.snapTo(start) }
                }
            },
            onDragEnd = { release() },
            onDragCancel = { release() },
        ) { change, _ ->
            animationScope.launch { position.snapTo(change.position) }
        }
    }

    private fun release() {
        animationScope.launch {
            launch { press.animateTo(0f, pressSpec) }
            launch { position.animateTo(start, positionSpec) }
        }
    }

    /**
     * For the surface's graphicsLayer: pressed, it grows by 4dp; dragged, it follows the finger
     * less and less the further it goes, and stretches along the drag.
     */
    fun stretch(scope: GraphicsLayerScope) = with(scope) {
        val width = size.width
        val height = size.height
        val scale = lerp(1f, 1f + 4.dp.toPx() / height, pressProgress)

        val maxOffset = size.minDimension
        val initialDerivative = 0.05f
        val offset = offset
        translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
        translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)

        val maxDragScale = 4.dp.toPx() / height
        val angle = atan2(offset.y, offset.x)
        scaleX = scale +
            maxDragScale * abs(cos(angle) * offset.x / size.maxDimension) * (width / height).fastCoerceAtMost(1f)
        scaleY = scale +
            maxDragScale * abs(sin(angle) * offset.y / size.maxDimension) * (height / width).fastCoerceAtMost(1f)
    }
}

/**
 * Follows one finger from down to up without consuming anything, and sees the touch first
 * ([PointerEventPass.Initial]), so the buttons inside still get their taps.
 */
private suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit,
    onDragEnd: (change: PointerInputChange) -> Unit,
    onDragCancel: () -> Unit,
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)
        onDragStart(down)
        onDrag(initialDown, Offset.Zero)
        val up = drag(initialDown.id) { onDrag(it, it.positionChange()) }
        if (up == null) onDragCancel() else onDragEnd(up)
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    if (currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed } ?: return dragEvent
            pointer = otherDown.id
        } else if (dragEvent.previousPosition != dragEvent.position) {
            return dragEvent
        }
    }
}
