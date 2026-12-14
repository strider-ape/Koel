package com.koel.app.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.koel.app.data.Playback
import com.koel.app.data.Recording
import com.koel.app.data.Waveform
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

/** A recording's waveform, measured in the background the first time it is shown. */
@Composable
fun rememberWaveform(r: Recording): ByteArray? {
    val context = LocalContext.current
    val levels by produceState<ByteArray?>(null, r.file.path, r.durationMs) {
        value = Waveform.load(context, r.file)
    }
    return levels
}

/** Where the loaded call is, updated ten times a second while it plays. */
@Composable
fun rememberPosition(now: Playback.Now): State<Long> {
    val position = remember { mutableLongStateOf(now.positionAtChange) }
    LaunchedEffect(now) {
        position.longValue = Playback.positionMs()
        while (now.playing) {
            delay(100)
            position.longValue = Playback.positionMs()
        }
    }
    return position
}

/**
 * Bars for [levels], the part before [progress] (0..1) in [played] and the rest in [rest].
 * Flat bars while the waveform is still being measured. Progress is read only while
 * drawing, so a playing call redraws without recomposing the screen.
 */
@Composable
fun WaveformBars(
    levels: ByteArray?,
    progress: () -> Float,
    played: Color,
    rest: Color,
    modifier: Modifier = Modifier,
    bar: Dp = 3.dp,
    gap: Dp = 2.dp,
    playhead: Color? = null,
) {
    Spacer(
        modifier.drawWithCache {
            val barPx = bar.toPx()
            val gapPx = gap.toPx()
            val step = barPx + gapPx
            val count = max(1, ((size.width + gapPx) / step).toInt())
            val values = levels?.let { Waveform.bars(it, count) }
            val minHeight = min(size.height, 2.dp.toPx())
            val heights = FloatArray(count) { i -> max(minHeight, (values?.get(i) ?: 0f) * size.height) }
            val start = (size.width - (count * step - gapPx)) / 2
            val radius = CornerRadius(barPx / 2)
            val rtl = layoutDirection == LayoutDirection.Rtl
            val headWidth = 2.dp.toPx()
            onDrawBehind {
                val p = progress().coerceIn(0f, 1f)
                for (i in 0 until count) {
                    val h = heights[i]
                    val x = start + i * step
                    drawRoundRect(
                        if ((i + 0.5f) / count <= p) played else rest,
                        Offset(if (rtl) size.width - x - barPx else x, (size.height - h) / 2),
                        Size(barPx, h),
                        radius,
                    )
                }
                if (playhead != null) {
                    val x = p * size.width
                    drawRoundRect(
                        playhead,
                        Offset((if (rtl) size.width - x else x) - headWidth / 2, 0f),
                        Size(headWidth, size.height),
                        CornerRadius(headWidth / 2),
                    )
                }
            }
        },
    )
}

/**
 * The player's waveform: tap or drag along it to move through the call. While dragging,
 * [onPreview] gets the fraction under the finger (and null when let go).
 */
@Composable
fun WaveformScrubber(
    levels: ByteArray?,
    progress: Float,
    onSeek: (Float) -> Unit,
    onPreview: (Float?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val preview by rememberUpdatedState(onPreview)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun fraction(x: Float, width: Int) = (x / width).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
    fun dragTo(f: Float?) {
        drag = f
        preview(f)
    }
    val c = MaterialTheme.colorScheme
    WaveformBars(
        levels = levels,
        progress = { drag ?: progress },
        played = c.primary,
        rest = c.onSurfaceVariant.copy(alpha = 0.3f),
        playhead = c.onSurface,
        modifier = modifier
            .pointerInput(rtl) { detectTapGestures { seek(fraction(it.x, size.width)) } }
            .pointerInput(rtl) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTo(fraction(it.x, size.width)) },
                    onDragEnd = {
                        drag?.let(seek)
                        dragTo(null)
                    },
                    onDragCancel = { dragTo(null) },
                ) { change, _ ->
                    change.consume()
                    dragTo(fraction(change.position.x, size.width))
                }
            }
            .semantics {
                contentDescription = "Position in the call"
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                setProgress { seek(it.coerceIn(0f, 1f)); true }
            },
    )
}
