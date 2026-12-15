package com.koel.app.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koel.app.R
import com.koel.app.data.CallFilter
import com.koel.app.data.LibraryFilter
import com.koel.app.data.Playback
import com.koel.app.data.Recording
import com.koel.app.ui.CallText
import com.koel.app.ui.CallerAvatar
import com.koel.app.ui.TimeText
import com.koel.app.ui.WaveformBars
import com.koel.app.ui.isolate
import com.koel.app.ui.rememberPosition
import com.koel.app.ui.rememberWaveform

/** Every call by day, each with its waveform. Search by name or number, filter by kind. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(
    recordings: List<Recording>?,
    now: Playback.Now,
    use24h: Boolean,
    bottomSpace: Dp,
    onOpen: (Recording) -> Unit,
    onPlay: (Recording) -> Unit,
    onAddFromFolder: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(CallFilter.ALL) }
    val shown = remember(recordings, query, filter) { recordings?.let { LibraryFilter.apply(it, query, filter) } }
    // Newest first already, so grouping keeps the days in order.
    val days = remember(shown) { shown.orEmpty().groupBy { CallText.dayOf(it.startedAt) } }
    val position = rememberPosition(now)
    val today = System.currentTimeMillis()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 16.dp, bottom = bottomSpace + 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "title") {
            Column(Modifier.padding(start = 8.dp, bottom = 16.dp)) {
                Text("Library", style = MaterialTheme.typography.displaySmallEmphasized)
                if (shown != null) Text(
                    TimeText.summary(shown.size, shown.sumOf { it.durationMs ?: 0 }),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!recordings.isNullOrEmpty()) {
            item(key = "search") { SearchField(query) { query = it } }
            item(key = "filters") { Filters(filter) { filter = it } }
        }
        when {
            recordings == null -> Unit
            recordings.isEmpty() -> item(key = "empty") {
                Message("Your calls will show up here", "With auto-record on, every call is saved by itself.")
                // After reinstalling Koel its own folder is empty, but the copies are still there.
                Column(Modifier.padding(start = 8.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Reinstalled Koel? The copies it saved, in Download/Koel or another folder, can come back.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onAddFromFolder) {
                        Icon(painterResource(R.drawable.ic_folder_open), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add calls from a folder")
                    }
                }
            }
            shown.isNullOrEmpty() -> item(key = "none") {
                Message("No calls match", "Try another name or number, or another filter.")
            }
        }
        days.forEach { (day, calls) ->
            item(key = "day $day") {
                Text(
                    CallText.day(calls.first().startedAt, today),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            itemsIndexed(calls, key = { _, r -> r.file.path }) { i, r ->
                CallTile(
                    r = r,
                    first = i == 0,
                    last = i == calls.lastIndex,
                    current = now.path == r.file.path,
                    playing = now.path == r.file.path && now.playing,
                    position = position,
                    use24h = use24h,
                    onOpen = { onOpen(r) },
                    onPlay = { onPlay(r) },
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(
                    "Search names and numbers",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search")
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

@Composable
private fun Filters(selected: CallFilter, onSelect: (CallFilter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CallFilter.entries.forEach { f ->
            FilterChip(selected = f == selected, onClick = { onSelect(f) }, label = { Text(f.label) })
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Message(title: String, text: String) {
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * One call. Calls of the same day sit together as one rounded block, like Settings: large
 * outer corners, small inner ones.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallTile(
    r: Recording,
    first: Boolean,
    last: Boolean,
    current: Boolean,
    playing: Boolean,
    position: State<Long>,
    use24h: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val outer = 24.dp
    val inner = 6.dp
    val shape = RoundedCornerShape(
        topStart = if (first) outer else inner, topEnd = if (first) outer else inner,
        bottomStart = if (last) outer else inner, bottomEnd = if (last) outer else inner,
    )
    val c = MaterialTheme.colorScheme
    val levels = rememberWaveform(r)
    Surface(
        onClick = onOpen,
        shape = shape,
        // Not a container colour: avatars use those, and would vanish into the tile.
        color = if (current) c.surfaceContainerHighest else c.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CallerAvatar(r, 44.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            isolate(r.displayName),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (r.starred) Icon(
                            painterResource(R.drawable.ic_star),
                            contentDescription = "Starred",
                            tint = c.primary,
                            modifier = Modifier.padding(start = 6.dp).size(16.dp),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(if (r.incoming) R.drawable.ic_call_received else R.drawable.ic_call_made),
                            contentDescription = if (r.incoming) "Incoming" else "Outgoing",
                            tint = c.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            listOfNotNull(
                                CallText.clock(r.startedAt, use24h),
                                r.durationMs?.let { TimeText.duration(it) },
                                if (r.name != null) r.number?.let(::isolate) else null,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (current) {
                    FilledTonalIconButton(
                        onClick = onPlay,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = c.primary, contentColor = c.onPrimary),
                    ) { PlayPauseIcon(playing) }
                } else {
                    IconButton(onClick = onPlay) { PlayPauseIcon(false) }
                }
            }
            Spacer(Modifier.height(10.dp))
            WaveformBars(
                levels = levels,
                progress = {
                    if (!current) 0f
                    else position.value.toFloat() / (Playback.durationMs() ?: r.durationMs ?: 1L).coerceAtLeast(1L)
                },
                played = c.primary,
                rest = c.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth().height(28.dp).padding(start = 58.dp, end = 8.dp),
            )
        }
    }
}

@Composable
private fun PlayPauseIcon(playing: Boolean) {
    Icon(
        painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
        contentDescription = if (playing) "Pause" else "Play",
    )
}
