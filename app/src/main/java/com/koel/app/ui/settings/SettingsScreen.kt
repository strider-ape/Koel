package com.koel.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koel.app.R
import com.koel.app.data.Exporter
import com.koel.app.data.KeepFor
import com.koel.app.service.ShizukuManager.State
import com.koel.app.ui.ShizukuHelp
import com.koel.app.ui.TimeText
import com.koel.app.ui.setup.SetupHelp

/** Settings, grouped the Expressive way: rounded groups of rows with small gaps. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    shizuku: State,
    shizukuMessage: String?,
    autoRecord: Boolean,
    enhance: Boolean,
    export: Boolean,
    /** Where copies go, as Settings names it. */
    copyFolder: String,
    copyFolderChosen: Boolean,
    keep: KeepFor,
    /** How many calls [KeepFor] would delete right now. */
    /** How many calls a setting would delete now; null while the calls are still loading. */
    expiredBy: ((KeepFor) -> Int)?,
    version: String,
    bottomSpace: Dp,
    onAutoRecord: (Boolean) -> Unit,
    onEnhance: (Boolean) -> Unit,
    onExport: (Boolean) -> Unit,
    onCopyToDownloads: () -> Unit,
    onChooseCopyFolder: () -> Unit,
    onKeep: (KeepFor) -> Unit,
    onAddFromFolder: () -> Unit,
    onShizukuAction: (ShizukuHelp.Action) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) KeepDialog(keep, expiredBy, onDismiss = { choosing = false }) {
        choosing = false
        onKeep(it)
    }
    var folders by rememberSaveable { mutableStateOf(false) }
    if (folders) FolderDialog(
        copyFolder, copyFolderChosen,
        onDismiss = { folders = false },
        onDownloads = { folders = false; onCopyToDownloads() },
        onChoose = { folders = false; onChooseCopyFolder() },
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = bottomSpace + 16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.displaySmallEmphasized, modifier = Modifier.padding(start = 8.dp, bottom = 20.dp))

        Group("Recording") {
            val sw = ShizukuHelp.autoRecordSwitch(shizuku, autoRecord)
            item(0, 4) { SwitchRow("Auto-record calls", sw.hint, autoRecord, sw.enabled, onAutoRecord) }
            item(1, 4) { SwitchRow("Enhance audio", "Cleans up and levels each call.", enhance, true, onEnhance) }
            item(2, 4) { SwitchRow("Save a copy", "Kept when Koel is uninstalled.", export, true, onExport) }
            item(3, 4) { ChoiceRow("Folder for copies", copyFolder, enabled = export) { folders = true } }
        }
        Group("Calls") {
            item(0, 2) {
                ChoiceRow(
                    "Delete old calls",
                    if (keep == KeepFor.FOREVER) "Never" else "${keep.label}. Starred calls are kept.",
                ) { choosing = true }
            }
            item(1, 2) {
                ActionRow("Add calls from a folder", "Brings back saved copies after Koel was reinstalled.", R.drawable.ic_folder_open, onAddFromFolder)
            }
        }
        Group("Shizuku") {
            val card = ShizukuHelp.card(shizuku)
            item(0, 1) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ShizukuHelp.label(shizuku), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            when {
                                shizuku == State.FAILED && shizukuMessage != null -> shizukuMessage
                                shizuku == State.NOT_INSTALLED -> "The free app Koel records calls through."
                                else -> "Needs starting again after every phone restart."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (card != null) FilledTonalButton(onClick = { onShizukuAction(card.action) }) { Text(card.button) }
                }
            }
        }
        Group("About") {
            item(0, 2) { LinkRow("Koel $version", "Source code and help on GitHub") { onOpenUrl(GITHUB) } }
            item(1, 2) { LinkRow("Setup guide", "Shizuku, wireless debugging and restarts") { onOpenUrl(SetupHelp.GUIDE_URL) } }
        }
    }
}

private const val GITHUB = "https://github.com/strider-ape/Koel"

private class GroupScope {
    val rows = mutableListOf<@Composable () -> Unit>()
    fun item(index: Int, count: Int, content: @Composable () -> Unit) {
        rows += {
            // Outer corners large, inner corners small: the group reads as one rounded block.
            val big = 24.dp
            val small = 6.dp
            Surface(
                shape = RoundedCornerShape(
                    topStart = if (index == 0) big else small, topEnd = if (index == 0) big else small,
                    bottomStart = if (index == count - 1) big else small, bottomEnd = if (index == count - 1) big else small,
                ),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) { content() }
        }
    }
}

@Composable
private fun Group(title: String, build: GroupScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { GroupScope().apply(build).rows.forEach { it() } }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Surface(onClick = { onChange(!checked) }, enabled = enabled, color = androidx.compose.ui.graphics.Color.Transparent) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
        }
    }
}

/** A setting with a few choices: shows the current one, and opens them on tap. */
@Composable
private fun ChoiceRow(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.alpha(if (enabled) 1f else 0.38f),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, icon: Int, onClick: () -> Unit) {
    Surface(onClick = onClick, color = androidx.compose.ui.graphics.Color.Transparent) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The choices for "Delete old calls". Choosing one that would delete calls straight away
 * says how many, and the button says so too, before anything is deleted.
 */
@Composable
private fun KeepDialog(current: KeepFor, expiredBy: ((KeepFor) -> Int)?, onDismiss: () -> Unit, onChoose: (KeepFor) -> Unit) {
    var choice by rememberSaveable { mutableStateOf(current) }
    // Counted again whenever the calls change. When the screen is rebuilt (rotation, dark mode)
    // they are loaded again, and until they are, nothing can be deleted without the warning.
    val count = if (choice == current) 0 else expiredBy?.invoke(choice)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete old calls") },
        text = {
            Column(Modifier.selectableGroup()) {
                KeepFor.entries.forEach { k ->
                    Row(
                        Modifier.fillMaxWidth().height(48.dp)
                            .selectable(selected = k == choice, role = Role.RadioButton, onClick = { choice = k }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = k == choice, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Text(k.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Starred calls and the copies in Download/Koel are always kept.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (count != null && count > 0) Text(
                    "${TimeText.calls(count)} will be deleted now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onChoose(choice) }, enabled = count != null) {
                Text(
                    when {
                        count == null -> "Counting calls…"
                        count > 0 -> "Delete ${TimeText.calls(count)}"
                        else -> "Done"
                    },
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Download/Koel, or a folder the user picks: on an SD card, or one a backup app syncs. */
@Composable
private fun FolderDialog(current: String, chosen: Boolean, onDismiss: () -> Unit, onDownloads: () -> Unit, onChoose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Folder for copies") },
        text = {
            Column(Modifier.selectableGroup()) {
                FolderOption(Exporter.DEFAULT_LABEL, selected = !chosen, onClick = onDownloads)
                if (chosen) FolderOption(current, selected = true, onClick = onDismiss)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Copies already saved stay where they are.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onChoose) { Text("Choose another folder") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun FolderOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = androidx.compose.ui.graphics.Color.Transparent) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
