package com.koel.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.koel.app.data.Playback
import com.koel.app.data.Prefs
import com.koel.app.data.Recording
import com.koel.app.service.CallRecorderService
import com.koel.app.service.ShizukuManager
import com.koel.app.ui.setup.Setup
import com.koel.app.ui.theme.KoelTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class MainActivity : ComponentActivity(), KoelActions {

    private val prefs by lazy { Prefs(this) }
    private val _hasAccess = MutableStateFlow(false)
    override val hasAccess: StateFlow<Boolean> = _hasAccess
    private val _accessBlocked = MutableStateFlow(false)
    override val accessBlocked: StateFlow<Boolean> = _accessBlocked

    override val version: String by lazy {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshAccess()
            startWatcherIfOn()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        refreshAccess()
        // Someone updating from an older Koel has already been through setup.
        if (!prefs.setupDecided) prefs.setupDone = Setup.alreadySetUp(prefs.autoRecord, ACCESS.any(::granted))
        setContent { KoelTheme { KoelApp(this) } }
    }

    override fun onResume() {
        super.onResume()
        refreshAccess()
        ShizukuManager.refresh()
        // The switch is saved in prefs, but the call watcher dies with the app process
        // (force stop, HyperOS memory cleaning). Bring it back whenever Koel is opened.
        // Done here, in the foreground, because Android 12+ blocks starting a foreground
        // service from the background.
        startWatcherIfOn()
    }

    override fun onStart() {
        super.onStart()
        Playback.connect(this)
    }

    override fun onStop() {
        super.onStop()
        Playback.disconnect() // a playing call carries on, with its controls in the notification
    }

    private fun startWatcherIfOn() {
        if (prefs.autoRecord && _hasAccess.value) CallRecorderService.start(this)
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun refreshAccess() {
        val missing = ACCESS.filterNot(::granted)
        _hasAccess.value = missing.isEmpty()
        // Android won't ask again once "don't allow" was chosen twice.
        _accessBlocked.value = missing.isNotEmpty() && prefs.askedAccess && missing.none(::shouldShowRequestPermissionRationale)
    }

    override fun requestAccess() {
        refreshAccess()
        if (_accessBlocked.value) {
            // Only the app's settings page can grant them now.
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            return
        }
        val missing = ACCESS.filterNot(::granted)
        prefs.askedAccess = true
        val ask = missing.toMutableList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !granted(Manifest.permission.POST_NOTIFICATIONS))
            ask += Manifest.permission.POST_NOTIFICATIONS
        permissionLauncher.launch(ask.toTypedArray())
    }

    override fun setAutoRecord(on: Boolean) {
        prefs.autoRecord = on
        if (on) startWatcherIfOn() else CallRecorderService.stop(this)
    }

    override fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
        if (intent != null) startActivity(intent) else getShizuku()
    }

    /** Opens Shizuku's Play Store page (see [ShizukuHelp.playStoreLinks] for the fallbacks). */
    override fun getShizuku() {
        for (link in ShizukuHelp.playStoreLinks(ShizukuManager.SHIZUKU_PACKAGE)) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, link.uri.toUri()).setPackage(link.openWith))
                return
            } catch (_: ActivityNotFoundException) {
                // try the next link
            }
        }
    }

    override fun share(r: Recording) {
        val uri = try {
            FileProvider.getUriForFile(this, "$packageName.files", r.file)
        } catch (_: IllegalArgumentException) {
            return
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("audio/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, r.displayName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(r.displayName, uri)
        startActivity(Intent.createChooser(send, null))
    }

    override fun dial(number: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, "tel:${Uri.encode(number)}".toUri()))
        } catch (_: ActivityNotFoundException) {
            // no phone app
        }
    }

    /**
     * HyperOS's "Background autostart" list (MIUI's "Autostart"). Koel's own App info page has no
     * Autostart switch there, so that is only the last resort.
     */
    override fun openAutostart() {
        val pages = listOf(
            Intent("miui.intent.action.OP_AUTO_START"),
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
        )
        for (page in pages) {
            try {
                startActivity(page)
                return
            } catch (_: ActivityNotFoundException) {
                // try the next page
            } catch (_: SecurityException) {
                // not open to other apps on this phone: try the next page
            }
        }
    }

    override fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            // no browser: nothing sensible to do
        }
    }

    companion object {
        /** What Koel can't work without: call state, who called, and their contact name. */
        private val ACCESS = listOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
        )
    }
}
