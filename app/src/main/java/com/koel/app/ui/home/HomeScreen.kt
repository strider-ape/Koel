package com.koel.app.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koel.app.R
import com.koel.app.data.Recording
import com.koel.app.ui.KoelMark
import com.koel.app.ui.TimeText
import com.koel.app.ui.isolate
import com.koel.app.ui.home.HomeStatus.Look
import kotlinx.coroutines.delay
import java.io.File

/** Home: what Koel is doing right now, the one thing to do about it, and the latest call. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    status: HomeStatus.Ui,
    recordingSince: Long?,
    latest: Recording?,
    playing: File?,
    use24h: Boolean,
    bottomSpace: Dp,
    onAction: (HomeStatus.Action) -> Unit,
    onPlay: (Recording) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 24.dp).padding(bottom = bottomSpace),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Koel",
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        Spacer(Modifier.weight(1f))
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth * 0.72f, 300.dp)
            val onShape = heroColors(status.look).second
            MorphingHero(status.look, Modifier.size(side)) {
                AnimatedContent(status.look == Look.RECORDING, label = "hero content") { recording ->
                    if (recording) RecordingClock(recordingSince)
                    else KoelMark(onShape, Modifier.size(width = side * 0.5f, height = side * 0.5f * 36f / 96f))
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        AnimatedContent(status.title, label = "title") {
            Text(it, style = MaterialTheme.typography.displaySmallEmphasized, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            status.subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        AnimatedVisibility(status.action != null) {
            Button(
                onClick = { status.action?.let(onAction) },
                modifier = Modifier.padding(top = 24.dp).heightIn(min = 56.dp),
                shapes = androidx.compose.material3.ButtonDefaults.shapes(),
            ) { Text(status.actionLabel.orEmpty(), style = MaterialTheme.typography.titleMedium) }
        }
        Spacer(Modifier.weight(1f))
        if (latest != null) {
            LatestCall(latest, latest.file == playing, use24h, onPlay = { onPlay(latest) }, onOpen = onOpenLibrary)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecordingClock(since: Long?) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    Text(
        TimeText.duration(if (since == null) 0 else now - since),
        style = MaterialTheme.typography.displayMediumEmphasized,
        color = MaterialTheme.colorScheme.onPrimary,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LatestCall(r: Recording, playing: Boolean, use24h: Boolean, onPlay: () -> Unit, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Latest", style = MaterialTheme.typography.labelMedium)
                Text(
                    isolate(r.displayName),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    TimeText.whenLabel(r.startedAt, System.currentTimeMillis(), use24h) +
                        (r.durationMs?.let { " · " + TimeText.duration(it) } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            // Round while stopped, a rounded square while playing (Expressive's shape change).
            val corner by animateIntAsState(if (playing) 30 else 50, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
            Box {
                FilledIconButton(
                    onClick = onPlay,
                    shape = RoundedCornerShape(corner),
                    modifier = Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(),
                ) {
                    Icon(
                        painterResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play),
                        contentDescription = if (playing) "Stop" else "Play",
                    )
                }
            }
        }
    }
}
