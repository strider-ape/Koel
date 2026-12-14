package com.koel.app.ui.home

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.koel.app.ui.home.HomeStatus.Look
import kotlin.math.sin

/** The shape, its colours and how fast it turns for each [Look]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun shapeOf(look: Look): RoundedPolygon = when (look) {
    Look.LISTENING -> MaterialShapes.Cookie12Sided
    Look.RECORDING -> MaterialShapes.SoftBurst
    Look.CONNECTING -> MaterialShapes.Cookie9Sided
    Look.OFF -> MaterialShapes.Circle
    Look.ATTENTION -> MaterialShapes.Cookie4Sided
}

private fun degreesPerSecond(look: Look): Float = when (look) {
    Look.LISTENING -> 10f
    Look.RECORDING -> 24f
    Look.CONNECTING -> 90f
    Look.OFF, Look.ATTENTION -> 0f
}

@Composable
fun heroColors(look: Look): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (look) {
        Look.LISTENING -> c.primaryContainer to c.onPrimaryContainer
        Look.RECORDING -> c.primary to c.onPrimary
        Look.CONNECTING -> c.secondaryContainer to c.onSecondaryContainer
        Look.OFF -> c.surfaceContainerHighest to c.onSurfaceVariant
        Look.ATTENTION -> c.tertiaryContainer to c.onTertiaryContainer
    }
}

/**
 * Home's big shape. It morphs from one Material shape to the next when Koel's state
 * changes, turns slowly while listening, and breathes while a call is recorded.
 */
@Composable
fun MorphingHero(look: Look, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    MorphingShape(
        shape = shapeOf(look),
        color = heroColors(look).first,
        degreesPerSecond = degreesPerSecond(look),
        breathe = look == Look.RECORDING,
        modifier = modifier,
        content = content,
    )

/**
 * A Material shape that morphs into the next one when [shape] changes, turns at
 * [degreesPerSecond] and, if [breathe], gently grows and shrinks. With animations turned
 * off in the phone's settings, it only changes shape.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingShape(
    shape: RoundedPolygon,
    color: Color,
    degreesPerSecond: Float,
    breathe: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var from by remember { mutableStateOf(shape) }
    var to by remember { mutableStateOf(shape) }
    val progress = remember { Animatable(1f) }
    val spring = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(shape) {
        if (shape !== to) {
            from = to
            to = shape
            progress.snapTo(0f)
            progress.animateTo(1f, spring)
        }
    }
    val morph = remember(from, to) { Morph(from, to) }

    val fill by animateColorAsState(color, MaterialTheme.motionScheme.slowEffectsSpec())
    val speed by animateFloatAsState(degreesPerSecond, MaterialTheme.motionScheme.slowEffectsSpec())
    val context = LocalContext.current
    val animate = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    var angle by remember { mutableFloatStateOf(0f) }
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) {
                val dt = (now - last) / 1e9f
                angle = (angle + dt * speed) % 360f
                seconds += dt
            }
            last = now
        }
    }

    val path = remember { Path() }
    val matrix = remember { Matrix() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.matchParentSize().graphicsLayer {
                // Read here, in the layer, so turning redraws without recomposing.
                val scale = if (breathe && animate) 1f + 0.03f * sin(seconds * 2.4f) else 1f
                rotationZ = angle
                scaleX = scale
                scaleY = scale
            },
        ) {
            path.rewind()
            morph.toPath(progress.value, path)
            matrix.reset()
            matrix.scale(size.width, size.height)
            path.transform(matrix)
            drawPath(path, fill)
        }
        content()
    }
}
