package com.koel.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.koel.app.data.Recording
import com.koel.app.data.Recordings
import com.koel.app.service.CallRecorderService
import com.koel.app.service.ShizukuManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestRuntimePermissions()
        setContent { MaterialTheme { Home() } }
    }

    override fun onResume() {
        super.onResume()
        ShizukuManager.refresh()
        // The switch is saved in prefs, but the call watcher dies with the app process
        // (force stop, HyperOS memory cleaning). Bring it back whenever Koel is opened.
        // Done here, in the foreground, because Android 12+ blocks starting a foreground
        // service from the background.
        if (com.koel.app.data.Prefs(this).autoRecord) CallRecorderService.start(this)
    }

    private fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
        if (intent != null) startActivity(intent) else getShizuku()
    }

    /** Opens Shizuku's Play Store page (see [ShizukuHelp.playStoreLinks] for the fallbacks). */
    private fun getShizuku() {
        for (link in ShizukuHelp.playStoreLinks(ShizukuManager.SHIZUKU_PACKAGE)) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, link.uri.toUri()).setPackage(link.openWith))
                return
            } catch (_: ActivityNotFoundException) {
                // try the next link
            }
        }
    }

    private fun requestRuntimePermissions() {
        val needed = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
    }

    @Composable
    private fun Home() {
        val state by ShizukuManager.state.collectAsStateWithLifecycle()
        val message by ShizukuManager.message.collectAsStateWithLifecycle()
        val prefs = remember { com.koel.app.data.Prefs(this) }
        var watching by remember { mutableStateOf(prefs.autoRecord) }
        var enhance by remember { mutableStateOf(prefs.enhanceAudio) }
        var export by remember { mutableStateOf(prefs.exportToDownloads) }
        var recordings by remember { mutableStateOf(Recordings.list(this)) }

        Scaffold { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Koel", style = MaterialTheme.typography.headlineMedium)

                StatusCard(ShizukuHelp.status(state), message)

                ShizukuHelp.card(state)?.let { help ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(help.title, style = MaterialTheme.typography.bodyMedium)
                            help.body?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            Button(onClick = {
                                when (help.action) {
                                    ShizukuHelp.Action.GET_SHIZUKU -> getShizuku()
                                    ShizukuHelp.Action.OPEN_SHIZUKU -> openShizuku()
                                    ShizukuHelp.Action.GRANT_PERMISSION -> ShizukuManager.requestPermission()
                                }
                            }) { Text(help.button) }
                        }
                    }
                }

                val switchUi = ShizukuHelp.autoRecordSwitch(state, watching)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(
                            "Auto-record calls",
                            trailing = {
                                Switch(
                                    checked = watching,
                                    enabled = switchUi.enabled,
                                    onCheckedChange = {
                                        watching = it
                                        prefs.autoRecord = it
                                        if (it) CallRecorderService.start(this@MainActivity)
                                        else CallRecorderService.stop(this@MainActivity)
                                    },
                                )
                            },
                        )
                        switchUi.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            "Enhance audio quality",
                            trailing = {
                                Switch(
                                    checked = enhance,
                                    onCheckedChange = { enhance = it; prefs.enhanceAudio = it },
                                )
                            },
                        )
                        Text(
                            "Cleans up and levels each recording (recommended).",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            "Save copy to Downloads",
                            trailing = {
                                Switch(
                                    checked = export,
                                    onCheckedChange = { export = it; prefs.exportToDownloads = it },
                                )
                            },
                        )
                        Text(
                            "Also saves each recording to Download/Koel so it's easy to find.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Row("Recordings", trailing = {
                    Button(onClick = { recordings = Recordings.list(this@MainActivity) }) {
                        Text("Refresh")
                    }
                })

                if (recordings.isEmpty()) {
                    Text("No recordings yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recordings) { RecordingRow(it) }
                    }
                }
            }
        }
    }

    @Composable
    private fun StatusCard(state: String, message: String?) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(state, fontWeight = FontWeight.SemiBold)
                if (message != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    @Composable
    private fun RecordingRow(r: Recording) {
        val fmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                // The name is wrapped in a first-strong isolate (FSI ... PDI) so a right-to-left
                // name (Persian, Arabic, Urdu) keeps its own order and doesn't flip the arrow.
                Text(
                    (if (r.incoming) "↓ " else "↑ ") + "\u2068${r.displayName}\u2069",
                    fontWeight = FontWeight.Medium,
                )
                if (r.name != null && r.number != null) {
                    Text("\u2068${r.number}\u2069", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "${fmt.format(Date(r.startedAt))}  ·  ${r.sizeBytes / 1024} KB",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    @Composable
    private fun Row(label: String, trailing: @Composable () -> Unit) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            trailing()
        }
    }
}
