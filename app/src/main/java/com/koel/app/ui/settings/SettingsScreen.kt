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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koel.app.R
import com.koel.app.service.ShizukuManager.State
import com.koel.app.ui.ShizukuHelp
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
    version: String,
    bottomSpace: Dp,
    onAutoRecord: (Boolean) -> Unit,
    onEnhance: (Boolean) -> Unit,
    onExport: (Boolean) -> Unit,
    onShizukuAction: (ShizukuHelp.Action) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 16.dp, bottom = bottomSpace + 16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.displaySmallEmphasized, modifier = Modifier.padding(start = 8.dp, bottom = 20.dp))

        Group("Recording") {
            val sw = ShizukuHelp.autoRecordSwitch(shizuku, autoRecord)
            item(0, 3) { SwitchRow("Auto-record calls", sw.hint, autoRecord, sw.enabled, onAutoRecord) }
            item(1, 3) { SwitchRow("Enhance audio", "Cleans up and levels each call.", enhance, true, onEnhance) }
            item(2, 3) { SwitchRow("Save copy to Downloads", "Also saves each call to Download/Koel.", export, true, onExport) }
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
