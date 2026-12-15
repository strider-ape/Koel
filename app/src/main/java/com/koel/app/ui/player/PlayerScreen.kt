package com.koel.app.ui.player

import android.provider.Settings
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koel.app.R
import com.koel.app.data.Playback
import com.koel.app.data.Recording
import com.koel.app.ui.CallText
import com.koel.app.ui.CallerAvatar
import com.koel.app.ui.TimeText
import com.koel.app.ui.WaveformScrubber
import com.koel.app.ui.isolate
import com.koel.app.ui.rememberPosition
import com.koel.app.ui.rememberWaveform

/** Speeds offered by the speed button. */
val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/**
 * One call: its waveform to move through, play controls, speed, and what to do with it.
 * Stacked when the window is tall; the caller beside the controls when it is wide.
 */
@Composable
fun PlayerScreen(
    r: Recording,
    now: Playback.Now,
    use24h: Boolean,
    onBack: () -> Unit,
    onStar: () -> Unit,
    onPlayPause: () -> Unit,
    onCall: (() -> Unit)?,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val loaded = now.path == r.file.path
    val playing = loaded && now.playing
    val position by rememberPosition(now)
    val levels = rememberWaveform(r)
    val total = (if (loaded) Playback.durationMs() else null) ?: r.durationMs ?: 0L
    val at = if (loaded) position.coerceIn(0, total) else 0L
    var preview by remember { mutableStateOf<Float?>(null) }
    val shownAt = preview?.let { (it * total).toLong() } ?: at

    val controls: @Composable (compact: Boolean) -> Unit = { compact ->
        Controls(
            levels = levels,
            progress = if (total > 0) at.toFloat() / total else 0f,
            shownAt = shownAt,
            total = total,
            loaded = loaded,
            playing = playing,
            compact = compact,
            onSeek = { f ->
                if (!loaded) onPlayPause()
                Playback.seekTo((f * total).toLong())
            },
            onPreview = { preview = it },
            onPlayPause = onPlayPause,
        )
        Spacer(Modifier.height(if (compact) 16.dp else 28.dp))
        Actions(now.speed, onCall, onShare, onDelete)
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
    ) {
        if (maxWidth > maxHeight) {
            // Wide (a phone on its side): the caller on the left, the controls on the right.
            val avatar = minOf(maxHeight * 0.4f, 160.dp)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BackRow(r.starred, onBack, onStar)
                    Spacer(Modifier.weight(1f))
                    TurningAvatar(r, playing, Modifier.size(avatar))
                    Spacer(Modifier.height(16.dp))
                    Caller(r, use24h, compact = true)
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(32.dp))
                // Centred when it fits, scrolls when it doesn't (a very short window).
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { controls(true) }
                }
            }
        } else {
            val avatar = minOf(maxWidth * 0.55f, maxHeight * 0.3f, 220.dp)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                BackRow(r.starred, onBack, onStar)
                Spacer(Modifier.weight(1f))
                TurningAvatar(r, playing, Modifier.size(avatar))
                Spacer(Modifier.height(28.dp))
                Caller(r, use24h, compact = false)
                Spacer(Modifier.weight(1f))
                controls(false)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun BackRow(starred: Boolean, onBack: () -> Unit, onStar: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        // Lined up with the text below: the icons' own touch areas stick out at the sides.
        IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
        }
        Spacer(Modifier.weight(1f))
        IconToggleButton(
            checked = starred,
            onCheckedChange = { onStar() },
            colors = IconButtonDefaults.iconToggleButtonColors(checkedContentColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.offset(x = 12.dp),
        ) {
            Icon(
                painterResource(if (starred) R.drawable.ic_star else R.drawable.ic_star_border),
                contentDescription = "Star",
            )
        }
    }
}

/** Who the call was with, and when. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Caller(r: Recording, use24h: Boolean, compact: Boolean) {
    Text(
        isolate(r.displayName),
        style = if (compact) MaterialTheme.typography.headlineMediumEmphasized else MaterialTheme.typography.displaySmallEmphasized,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (r.name != null && r.number != null) Text(
        isolate(r.number),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        (if (r.incoming) "Incoming call · " else "Outgoing call · ") +
            TimeText.whenLabel(r.startedAt, System.currentTimeMillis(), use24h),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** The waveform to move through, the times under it, and back / play / forward. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Controls(
    levels: ByteArray?,
    progress: Float,
    shownAt: Long,
    total: Long,
    loaded: Boolean,
    playing: Boolean,
    compact: Boolean,
    onSeek: (Float) -> Unit,
    onPreview: (Float?) -> Unit,
    onPlayPause: () -> Unit,
) {
    WaveformScrubber(
        levels = levels,
        progress = progress,
        onSeek = onSeek,
        onPreview = onPreview,
        modifier = Modifier.fillMaxWidth().height(if (compact) 56.dp else 72.dp),
    )
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(TimeText.duration(shownAt), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.weight(1f))
        Text(
            if (total > 0) TimeText.duration(total) else "",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(if (compact) 12.dp else 20.dp))

    val skip = if (compact) 56.dp else 64.dp
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        SkipButton(forward = false, enabled = loaded, size = skip) { Playback.skipBack() }
        // Round while paused, a rounded square while playing.
        val corner by animateIntAsState(if (playing) 30 else 50, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
        FilledIconButton(
            onClick = onPlayPause,
            shape = RoundedCornerShape(corner),
            modifier = Modifier.size(if (compact) 80.dp else 96.dp),
        ) {
            Icon(
                painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = if (playing) "Pause" else "Play",
                modifier = Modifier.size(if (compact) 36.dp else 40.dp),
            )
        }
        SkipButton(forward = true, enabled = loaded, size = skip) { Playback.skipForward() }
    }
}

/** Speed, call back, share and delete. */
@Composable
private fun Actions(speed: Float, onCall: (() -> Unit)?, onShare: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        SpeedAction(speed)
        if (onCall != null) IconAction(R.drawable.ic_call, "Call", onCall)
        IconAction(R.drawable.ic_share, "Share", onShare)
        IconAction(R.drawable.ic_delete, "Delete", onDelete)
    }
}

/**
 * The caller's shape, turning slowly while the call plays (still if animations are off).
 * Only the shape turns: the letter on it stays upright.
 */
@Composable
private fun TurningAvatar(r: Recording, playing: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val animate = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, animate) {
        if (!playing || !animate) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { t ->
            if (last != 0L) angle = (angle + (t - last) / 1e9f * 12f) % 360f
            last = t
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        CallerAvatar(r, maxWidth, turn = { angle })
    }
}

/** Back or forward 10 seconds: the replay arrow (mirrored for forward) with "10" inside. */
@Composable
private fun SkipButton(forward: Boolean, enabled: Boolean, size: Dp, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size).semantics {
            contentDescription = if (forward) "Forward 10 seconds" else "Back 10 seconds"
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_replay),
                contentDescription = null,
                modifier = Modifier.size(40.dp).graphicsLayer { scaleX = if (forward) -1f else 1f },
            )
            // Sits inside the arrow's circle, whose centre is a little below the icon's.
            Text(
                "10",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 9.sp),
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/**
 * A labelled action: the pill and its label are one button, so tapping either works and
 * TalkBack reads it once.
 */
@Composable
private fun Action(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(width = 64.dp, height = 48.dp),
        ) { Box(contentAlignment = Alignment.Center) { content() } }
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun IconAction(icon: Int, label: String, onClick: () -> Unit) =
    Action(label, onClick) { Icon(painterResource(icon), contentDescription = null) }

@Composable
private fun SpeedAction(speed: Float) {
    var open by remember { mutableStateOf(false) }
    Box {
        Action("Speed", onClick = { open = true }) {
            Text(CallText.speed(speed), style = MaterialTheme.typography.titleSmall)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SPEEDS.forEach { s ->
                DropdownMenuItem(
                    text = { Text(if (s == 1f) "1× (normal)" else CallText.speed(s)) },
                    onClick = {
                        Playback.setSpeed(s)
                        open = false
                    },
                )
            }
        }
    }
}
