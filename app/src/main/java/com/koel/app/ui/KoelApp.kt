package com.koel.app.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.koel.app.R
import com.koel.app.data.Playback
import com.koel.app.data.Prefs
import com.koel.app.data.Recording
import com.koel.app.data.Recordings
import com.koel.app.service.RecorderStatus
import com.koel.app.service.ShizukuManager
import com.koel.app.ui.home.HomeScreen
import com.koel.app.ui.home.HomeStatus
import com.koel.app.ui.library.LibraryScreen
import com.koel.app.ui.settings.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

enum class Screen { HOME, LIBRARY, SETTINGS }

/** What the screens need from the activity: permissions, other apps and the call watcher. */
interface KoelActions {
    /** Phone, call log and contacts permissions are all granted. */
    val hasAccess: StateFlow<Boolean>
    fun requestAccess()
    fun getShizuku()
    fun openShizuku()
    fun setAutoRecord(on: Boolean)
    fun openUrl(url: String)
    val version: String
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun KoelApp(actions: KoelActions) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val shizuku by ShizukuManager.state.collectAsStateWithLifecycle()
    val shizukuMessage by ShizukuManager.message.collectAsStateWithLifecycle()
    val recordingSince by RecorderStatus.recordingSince.collectAsStateWithLifecycle()
    val saved by RecorderStatus.saved.collectAsStateWithLifecycle()
    val hasAccess by actions.hasAccess.collectAsStateWithLifecycle()
    val playing by Playback.playing.collectAsStateWithLifecycle()
    var autoRecord by remember { mutableStateOf(prefs.autoRecord) }
    var enhance by remember { mutableStateOf(prefs.enhanceAudio) }
    var export by remember { mutableStateOf(prefs.exportToDownloads) }
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }

    // The list reloads by itself: when a call is saved and whenever Koel comes back on screen.
    var recordings by remember { mutableStateOf<List<Recording>?>(null) }
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    LaunchedEffect(saved, resumes) {
        recordings = withContext(Dispatchers.IO) { Recordings.list(context) }
    }
    val use24h = DateFormat.is24HourFormat(context)

    BackHandler(screen != Screen.HOME) { screen = Screen.HOME }
    val bottomSpace = 96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    fun setAuto(on: Boolean) {
        autoRecord = on
        actions.setAutoRecord(on)
    }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            val enter = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            val exit = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(
                screen,
                transitionSpec = { fadeIn(enter) togetherWith fadeOut(exit) },
                label = "screen",
            ) { s ->
                when (s) {
                    Screen.HOME -> HomeScreen(
                        status = HomeStatus.of(shizuku, autoRecord, hasAccess, recordingSince != null),
                        recordingSince = recordingSince,
                        latest = recordings?.firstOrNull(),
                        playing = playing,
                        use24h = use24h,
                        bottomSpace = bottomSpace,
                        onAction = { action ->
                            when (action) {
                                HomeStatus.Action.ALLOW_ACCESS -> actions.requestAccess()
                                HomeStatus.Action.GET_SHIZUKU -> actions.getShizuku()
                                HomeStatus.Action.OPEN_SHIZUKU -> actions.openShizuku()
                                HomeStatus.Action.ALLOW_SHIZUKU -> ShizukuManager.requestPermission()
                                HomeStatus.Action.TRY_AGAIN -> ShizukuManager.refresh()
                                HomeStatus.Action.TURN_ON -> setAuto(true)
                            }
                        },
                        onPlay = { Playback.toggle(it.file) },
                        onOpenLibrary = { screen = Screen.LIBRARY },
                    )
                    Screen.LIBRARY -> LibraryScreen(
                        recordings = recordings,
                        playing = playing,
                        use24h = use24h,
                        bottomSpace = bottomSpace,
                        onPlay = { Playback.toggle(it.file) },
                    )
                    Screen.SETTINGS -> SettingsScreen(
                        shizuku = shizuku,
                        shizukuMessage = shizukuMessage,
                        autoRecord = autoRecord,
                        enhance = enhance,
                        export = export,
                        version = actions.version,
                        bottomSpace = bottomSpace,
                        onAutoRecord = ::setAuto,
                        onEnhance = { enhance = it; prefs.enhanceAudio = it },
                        onExport = { export = it; prefs.exportToDownloads = it },
                        onShizukuAction = {
                            when (it) {
                                ShizukuHelp.Action.GET_SHIZUKU -> actions.getShizuku()
                                ShizukuHelp.Action.OPEN_SHIZUKU -> actions.openShizuku()
                                ShizukuHelp.Action.GRANT_PERMISSION -> ShizukuManager.requestPermission()
                            }
                        },
                        onOpenUrl = actions::openUrl,
                    )
                }
            }

            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            ) {
                ToolbarItem(screen == Screen.HOME, R.drawable.ic_nav_home, "Home") { screen = Screen.HOME }
                ToolbarItem(screen == Screen.LIBRARY, R.drawable.ic_nav_library, "Library") { screen = Screen.LIBRARY }
                ToolbarItem(screen == Screen.SETTINGS, R.drawable.ic_nav_settings, "Settings") { screen = Screen.SETTINGS }
            }
        }
    }
}

/** The selected place shows its name in a filled pill; the others are just icons. */
@Composable
private fun RowScope.ToolbarItem(selected: Boolean, @DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(label)
            }
        }
    } else {
        IconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = label) }
    }
}
