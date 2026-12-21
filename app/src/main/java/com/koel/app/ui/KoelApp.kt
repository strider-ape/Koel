package com.koel.app.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.koel.app.R
import com.koel.app.data.Exporter
import com.koel.app.data.Importer
import com.koel.app.data.KeepFor
import com.koel.app.data.Playback
import com.koel.app.data.Prefs
import com.koel.app.data.Recording
import com.koel.app.data.Recordings
import com.koel.app.data.Retention
import com.koel.app.data.Waveform
import com.koel.app.service.Autostart
import com.koel.app.service.CopyProblems
import com.koel.app.service.RecorderStatus
import com.koel.app.service.ShizukuManager
import com.koel.app.ui.home.HomeScreen
import com.koel.app.ui.home.HomeStatus
import com.koel.app.ui.library.LibraryScreen
import com.koel.app.ui.navbar.GlassNavBar
import com.koel.app.ui.navbar.NavTab
import com.koel.app.ui.player.PlayerScreen
import com.koel.app.ui.settings.SettingsScreen
import com.koel.app.ui.setup.Setup
import com.koel.app.ui.setup.SetupScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, LIBRARY, SETTINGS, PLAYER }

/** What the screens need from the activity: permissions, other apps and the call watcher. */
interface KoelActions {
    /** Phone, call log and contacts permissions are all granted. */
    val hasAccess: StateFlow<Boolean>
    /** Android won't ask for them again: [requestAccess] opens Koel's settings page instead. */
    val accessBlocked: StateFlow<Boolean>
    fun requestAccess()
    fun getShizuku()
    fun openShizuku()
    fun setAutoRecord(on: Boolean)
    fun openUrl(url: String)
    /** Xiaomi's Autostart page, where Koel can be allowed to start by itself. */
    fun openAutostart()
    /** Offers a recording to another app (messages, mail, Drive). */
    fun share(r: Recording)
    /** Opens the phone app with [number] ready to call. */
    fun dial(number: String)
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
    val accessBlocked by actions.accessBlocked.collectAsStateWithLifecycle()
    val now by Playback.now.collectAsStateWithLifecycle()
    var autoRecord by remember { mutableStateOf(prefs.autoRecord) }
    var enhance by remember { mutableStateOf(prefs.enhanceAudio) }
    var export by remember { mutableStateOf(prefs.exportToDownloads) }
    var starred by remember { mutableStateOf(prefs.starred) }
    var keep by remember { mutableStateOf(KeepFor.of(prefs.keepDays)) }
    var copyFolder by remember { mutableStateOf(prefs.copyFolder) }
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var playerPath by rememberSaveable { mutableStateOf<String?>(null) }
    var playerBack by rememberSaveable { mutableStateOf(Screen.LIBRARY) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // The list reloads by itself: when a call is saved and whenever Koel comes back on screen.
    var recordings by remember { mutableStateOf<List<Recording>?>(null) }
    var resumes by remember { mutableIntStateOf(0) }
    var changes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    LaunchedEffect(saved, resumes, changes) {
        // Copies that couldn't be saved before, then "Delete old calls", which keeps a call until
        // its copy is saved. Both first, so the list never shows a call that is about to go.
        withContext(Dispatchers.IO) { CopyProblems.show(context, Exporter.retry(context)) }
        val gone = withContext(Dispatchers.IO) { Retention.apply(context) }
        gone.forEach { Playback.forget(it.path) }
        val list = withContext(Dispatchers.IO) { Recordings.list(context) }
        recordings = list
        withContext(Dispatchers.IO) {
            Waveform.prune(Waveform.cacheDir(context), list.map { Waveform.key(it.file) }.toSet())
        }
    }
    val use24h = DateFormat.is24HourFormat(context)

    // Xiaomi's Autostart switch: read again whenever Koel comes back, as after changing it.
    var autostartOff by remember { mutableStateOf(false) }
    LaunchedEffect(shizuku, resumes) {
        if (shizuku != ShizukuManager.State.READY) return@LaunchedEffect
        autostartOff = withContext(Dispatchers.IO) { Autostart.read(ShizukuManager.service) } == Autostart.OFF
    }
    // What the screens show: the calls with their stars.
    val calls = remember(recordings, starred) {
        recordings?.map { if (it.file.name in starred) it.copy(starred = true) else it }
    }

    fun toggleStar(r: Recording) {
        starred = if (r.file.name in starred) starred - r.file.name else starred + r.file.name
        prefs.starred = starred
    }

    fun setKeep(k: KeepFor) {
        keep = k
        prefs.keepDays = k.days
        changes++ // deletes what is now too old, and reloads
    }

    // "Folder for copies": Koel checks it can write there, then keeps access to it.
    val chooseCopyFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) { Exporter.canWrite(context, tree) } && Exporter.keepAccess(context, tree)
            if (!ok) {
                snackbar.showSnackbar("Koel can't save to that folder")
                return@launch
            }
            if (copyFolder != tree.toString()) Exporter.releaseAccess(context, copyFolder)
            copyFolder = tree.toString()
            prefs.copyFolder = copyFolder
            snackbar.showSnackbar("Copies will be saved to ${Exporter.folderLabel(copyFolder)}")
        }
    }
    fun copyToDownloads() {
        Exporter.releaseAccess(context, copyFolder)
        copyFolder = null
        prefs.copyFolder = null
    }

    // "Add calls from a folder": the user picks the folder, Koel copies back what it lacks.
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        scope.launch {
            val now = System.currentTimeMillis()
            // Calls "Delete old calls" would delete straight away aren't brought back.
            val result = withContext(Dispatchers.IO) {
                Importer.copyFrom(context, tree) { name ->
                    Retention.isExpired(name, Recordings.startedAt(File(name)), keep, now, starred)
                }
            }
            if (result != null && result.added > 0) changes++
            snackbar.showSnackbar(if (result == null) "Couldn't read that folder" else TimeText.imported(result, keep))
        }
    }
    fun addFromFolder() = pickFolder.launch(Exporter.folderUri(copyFolder))

    fun back() {
        screen = if (screen == Screen.PLAYER) playerBack else Screen.HOME
    }
    BackHandler(screen != Screen.HOME, ::back)

    /** Under the name in the playback notification: "Incoming call · Today 6:52 pm". */
    fun subtitle(r: Recording) = (if (r.incoming) "Incoming call · " else "Outgoing call · ") +
        TimeText.whenLabel(r.startedAt, System.currentTimeMillis(), use24h)

    fun toggle(r: Recording) = Playback.toggle(r, subtitle(r))

    /** Opens the player on [r] and plays it, unless it is already the one loaded. */
    fun open(r: Recording) {
        if (screen != Screen.PLAYER) playerBack = screen
        playerPath = r.file.path
        screen = Screen.PLAYER
        if (now.path != r.file.path) Playback.play(r, subtitle(r))
    }

    // The call in the bin while Undo is offered, and who it was with. Kept when the screen is
    // rebuilt (rotation, dark mode), which offers Undo again instead of losing it.
    var undoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var undoName by rememberSaveable { mutableStateOf("") }

    /** Moves [r] to the bin and offers Undo for a few seconds before it is gone for good. */
    fun delete(r: Recording) {
        Playback.forget(r.file.path)
        if (screen == Screen.PLAYER) screen = playerBack
        scope.launch {
            val trashed: File? = withContext(Dispatchers.IO) { Recordings.trash(r.file) }
            if (trashed == null) {
                snackbar.showSnackbar("Couldn't delete this call")
                return@launch
            }
            changes++
            // An earlier deletion still offering Undo is now final.
            undoPath?.let { earlier -> withContext(Dispatchers.IO) { File(earlier).delete() } }
            undoPath = trashed.path
            undoName = r.displayName
        }
    }

    LaunchedEffect(undoPath) {
        val path = undoPath ?: return@LaunchedEffect
        val trashed = File(path)
        // Koel was closed meanwhile, which empties the bin: nothing left to bring back.
        if (!trashed.exists()) {
            undoPath = null
            return@LaunchedEffect
        }
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(
            "Call with ${isolate(undoName)} deleted",
            actionLabel = "Undo",
            duration = SnackbarDuration.Long,
        )
        undoPath = null
        // Done even if the screen is rebuilt meanwhile: Undo isn't offered again after this.
        val restored = withContext(NonCancellable + Dispatchers.IO) {
            if (result == SnackbarResult.ActionPerformed) {
                Recordings.restore(trashed) != null
            } else {
                trashed.delete()
                false
            }
        }
        if (restored) changes++
        else if (result == SnackbarResult.ActionPerformed) snackbar.showSnackbar("Couldn't bring this call back")
    }

    // The call shown in the player was deleted elsewhere (or never loaded): go back.
    val playerRecording = calls?.firstOrNull { it.file.path == playerPath }
    LaunchedEffect(screen, calls, playerRecording) {
        if (screen == Screen.PLAYER && calls != null && playerRecording == null) back()
    }

    fun setAuto(on: Boolean) {
        autoRecord = on
        actions.setAutoRecord(on)
    }

    // First-run setup, until every step is done or it is skipped.
    var setupDone by remember { mutableStateOf(prefs.setupDone) }
    fun finishSetup() {
        prefs.setupDone = true
        setupDone = true
    }
    val setupStep = Setup.current(hasAccess, shizuku, autoRecord)
    LaunchedEffect(setupDone, setupStep) {
        if (!setupDone && setupStep == null) finishSetup()
    }
    val enter = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val exit = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    // Each place keeps its state while another is shown: the Library its search, filter and
    // scroll while a call is open in the player.
    val places = rememberSaveableStateHolder()

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            setupDone,
            transitionSpec = { fadeIn(enter) togetherWith fadeOut(exit) },
            label = "setup",
        ) { done ->
            if (!done) {
                SetupScreen(
                    // Briefly null as the last step completes, while this fades out.
                    ui = Setup.of(setupStep ?: Setup.Step.RECORD, shizuku, accessBlocked, shizukuMessage),
                    onAction = { action ->
                        when (action) {
                            Setup.Action.ALLOW_ACCESS -> actions.requestAccess()
                            Setup.Action.GET_SHIZUKU -> actions.getShizuku()
                            Setup.Action.OPEN_SHIZUKU -> actions.openShizuku()
                            Setup.Action.ALLOW_SHIZUKU -> ShizukuManager.requestPermission()
                            Setup.Action.TRY_AGAIN -> ShizukuManager.refresh()
                            Setup.Action.TURN_ON -> setAuto(true)
                        }
                    },
                    onSkip = ::finishSetup,
                    onOpenUrl = actions::openUrl,
                )
            } else {
                // What the bottom bar's glass shows, blurred: the screens under it.
                val backdrop = rememberLayerBackdrop()
                // Keeps every screen clear of a navigation bar or camera cutout at the side (a phone
                // on its side); the background still reaches the edges.
                BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                    // A wide window (a phone on its side) is short: the toolbar goes down the side
                    // there, so the screens keep their height.
                    val wide = maxWidth > maxHeight
                    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val bottomSpace = if (wide) navigationBar else 88.dp + navigationBar
                    val sideSpace = if (wide) 88.dp else 0.dp
                    AnimatedContent(
                        screen,
                        transitionSpec = { fadeIn(enter) togetherWith fadeOut(exit) },
                        label = "screen",
                        modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
                    ) { s ->
                        Box(Modifier.fillMaxSize().padding(start = if (s == Screen.PLAYER) 0.dp else sideSpace)) {
                            val place: @Composable () -> Unit = {
                                when (s) {
                                    Screen.HOME -> HomeScreen(
                                        status = HomeStatus.of(shizuku, autoRecord, hasAccess, recordingSince != null, autostartOff),
                                        recordingSince = recordingSince,
                                        latest = calls?.firstOrNull(),
                                        playingPath = now.path.takeIf { now.playing },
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
                                                HomeStatus.Action.OPEN_AUTOSTART -> actions.openAutostart()
                                            }
                                        },
                                        onPlay = ::toggle,
                                        onOpen = ::open,
                                        onOpenUrl = actions::openUrl,
                                    )
                                    Screen.LIBRARY -> LibraryScreen(
                                        recordings = calls,
                                        now = now,
                                        use24h = use24h,
                                        bottomSpace = bottomSpace,
                                        onOpen = ::open,
                                        onPlay = ::toggle,
                                        onAddFromFolder = ::addFromFolder,
                                    )
                                    Screen.PLAYER -> playerRecording?.let { r ->
                                        PlayerScreen(
                                            r = r,
                                            now = now,
                                            use24h = use24h,
                                            onBack = ::back,
                                            onStar = { toggleStar(r) },
                                            onPlayPause = { toggle(r) },
                                            onCall = r.number?.let { n -> { actions.dial(n) } },
                                            onShare = { actions.share(r) },
                                            onDelete = { delete(r) },
                                        )
                                    }
                                    Screen.SETTINGS -> SettingsScreen(
                                        shizuku = shizuku,
                                        shizukuMessage = shizukuMessage,
                                        autoRecord = autoRecord,
                                        enhance = enhance,
                                        export = export,
                                        copyFolder = Exporter.folderLabel(copyFolder),
                                        copyFolderChosen = copyFolder != null,
                                        keep = keep,
                                        expiredBy = calls?.let { list ->
                                            { k ->
                                                // Calls still waiting for their copy are kept too.
                                                val kept = starred + Exporter.waiting(context)
                                                Retention.expired(list, k, System.currentTimeMillis(), kept).size
                                            }
                                        },
                                        version = actions.version,
                                        bottomSpace = bottomSpace,
                                        onAutoRecord = ::setAuto,
                                        onEnhance = { enhance = it; prefs.enhanceAudio = it },
                                        onExport = { export = it; prefs.exportToDownloads = it },
                                        onCopyToDownloads = ::copyToDownloads,
                                        onChooseCopyFolder = { chooseCopyFolder.launch(Exporter.folderUri(copyFolder)) },
                                        onKeep = ::setKeep,
                                        onAddFromFolder = ::addFromFolder,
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
                            // The player starts afresh for each call.
                            if (s == Screen.PLAYER) place() else places.SaveableStateProvider(s.name, place)
                        }
                    }

                    // Under the clear status bar: a list scrolled up goes behind this instead of
                    // running into the clock. The same colour as the screens, so it only shows then.
                    Box(
                        Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                            .background(MaterialTheme.colorScheme.surface),
                    )

                    if (wide) {
                        AnimatedVisibility(
                            screen != Screen.PLAYER,
                            enter = slideInHorizontally { -it * 2 },
                            exit = slideOutHorizontally { -it * 2 },
                            modifier = Modifier.align(Alignment.CenterStart),
                        ) {
                            VerticalFloatingToolbar(
                                expanded = true,
                                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                                modifier = Modifier.padding(start = 16.dp),
                            ) {
                                Places.forEach { (place, tab) ->
                                    ToolbarItem(screen == place, tab.icon, tab.label) { screen = place }
                                }
                            }
                        }
                    } else {
                        // It springs up past its place and settles, and drops away the same way.
                        val bounce = tween<IntOffset>(400, easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f))
                        AnimatedVisibility(
                            screen != Screen.PLAYER,
                            enter = slideInVertically(bounce) { it } + fadeIn(tween(400)),
                            exit = slideOutVertically(bounce) { it } + fadeOut(tween(400)),
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            // Under the player, the bar shows where Back goes.
                            val shown = if (screen == Screen.PLAYER) playerBack else screen
                            GlassNavBar(
                                tabs = Places.map { it.second },
                                selected = Places.indexOfFirst { it.first == shown }.coerceAtLeast(0),
                                backdrop = backdrop,
                                onSelect = { screen = Places[it].first },
                                modifier = Modifier.navigationBarsPadding().padding(bottom = 8.dp),
                            )
                        }
                    }
                    SnackbarHost(
                        snackbar,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomSpace + if (wide) 16.dp else 0.dp),
                    )
                }
            }
        }
    }
}

/** The places in the bottom bar and down the side, in order. */
private val Places = listOf(
    Screen.HOME to NavTab(R.drawable.ic_nav_home, "Home"),
    Screen.LIBRARY to NavTab(R.drawable.ic_nav_library, "Library"),
    Screen.SETTINGS to NavTab(R.drawable.ic_nav_settings, "Settings"),
)

/** Down the side there is no room for names: the selected place is a filled icon. */
@Composable
private fun ToolbarItem(selected: Boolean, @DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    if (selected) {
        FilledIconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = label) }
    } else {
        IconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = label) }
    }
}
