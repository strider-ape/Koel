package com.koel.app.ui.setup

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.koel.app.R
import com.koel.app.ui.KoelMark
import com.koel.app.ui.home.MorphingShape
import com.koel.app.ui.setup.Setup.Need
import com.koel.app.ui.setup.Setup.Step

/**
 * First-run setup: where it is ("Step 2 of 3"), the step's shape, what it's for, and one
 * button. Stacked when the window is tall; the shape beside the words when it is wide.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SetupScreen(
    ui: Setup.Ui,
    onAction: (Setup.Action) -> Unit,
    onSkip: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    var help by rememberSaveable { mutableStateOf<SetupHelp.Topic?>(null) }
    val reasons = if (ui.explainsNeeds) {
        Setup.reasons(notifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
    } else {
        emptyList()
    }

    val header: @Composable () -> Unit = { Header(ui) { onSkip() } }
    val words: @Composable () -> Unit = { Words(ui, reasons) }
    val buttons: @Composable () -> Unit = { Buttons(ui, onAction) { help = it } }

    BoxWithConstraints(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        if (maxWidth > maxHeight) {
            val side = minOf(maxWidth * 0.3f, maxHeight * 0.6f, 240.dp)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    header()
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { StepShape(ui, side) }
                }
                Spacer(Modifier.width(32.dp))
                // Centred when it fits, scrolls when it doesn't.
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        words()
                        Spacer(Modifier.height(24.dp))
                        buttons()
                    }
                }
            }
        } else {
            // A smaller shape when the permissions are listed under it.
            val side = if (reasons.isEmpty()) minOf(maxWidth * 0.6f, maxHeight * 0.32f, 260.dp)
            else minOf(maxWidth * 0.35f, maxHeight * 0.14f, 140.dp)
            Column(Modifier.fillMaxSize()) {
                header()
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StepShape(ui, side)
                        Spacer(Modifier.height(if (reasons.isEmpty()) 32.dp else 20.dp))
                        words()
                    }
                }
                buttons()
            }
        }
    }

    help?.let { topic -> HelpSheet(topic, onDismiss = { help = null }, onOpenUrl = onOpenUrl) }
}

/** "Step 2 of 3", Skip, and a wavy line that fills as the steps are done. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Header(ui: Setup.Ui, onSkip: () -> Unit) {
    val progress by animateFloatAsState(
        ui.number.toFloat() / Setup.COUNT,
        MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "steps",
    )
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Step ${ui.number} of ${Setup.COUNT}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSkip) { Text("Skip") }
        }
        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

/** Each step has its own shape and colour; it spins quickly while Koel waits. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepShape(ui: Setup.Ui, side: Dp) {
    val c = MaterialTheme.colorScheme
    val (shape: RoundedPolygon, colors: Pair<Color, Color>) = when (ui.step) {
        Step.ACCESS -> MaterialShapes.Cookie7Sided to (c.secondaryContainer to c.onSecondaryContainer)
        Step.SHIZUKU -> MaterialShapes.Clover8Leaf to (c.tertiaryContainer to c.onTertiaryContainer)
        // Home's "Listening" shape, so the last step leads straight into it.
        Step.RECORD -> MaterialShapes.Cookie12Sided to (c.primaryContainer to c.onPrimaryContainer)
    }
    val waiting = ui.action == null
    MorphingShape(
        shape = shape,
        color = colors.first,
        degreesPerSecond = if (waiting) 90f else 8f,
        breathe = false,
        modifier = Modifier.size(side),
    ) {
        when (ui.step) {
            Step.ACCESS -> Icon(painterResource(R.drawable.ic_call), null, tint = colors.second, modifier = Modifier.size(side * 0.32f))
            Step.SHIZUKU -> Icon(painterResource(R.drawable.ic_adb), null, tint = colors.second, modifier = Modifier.size(side * 0.32f))
            Step.RECORD -> KoelMark(colors.second, Modifier.width(side * 0.5f))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Words(ui: Setup.Ui, reasons: List<Setup.Reason>) {
    val enter = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val exit = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedContent(
        ui.title to ui.body,
        transitionSpec = { fadeIn(enter) togetherWith fadeOut(exit) },
        label = "words",
    ) { (title, body) ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                style = MaterialTheme.typography.displaySmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    if (reasons.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                reasons.forEach { ReasonRow(it) }
            }
        }
    }
}

@Composable
private fun ReasonRow(r: Setup.Reason) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(
                        when (r.need) {
                            Need.PHONE -> R.drawable.ic_call
                            Need.CALL_LOG -> R.drawable.ic_history
                            Need.CONTACTS -> R.drawable.ic_person
                            Need.NOTIFICATIONS -> R.drawable.ic_notifications
                        },
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(r.title, style = MaterialTheme.typography.titleMedium)
            Text(r.why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The step's one button (a loading shape while Koel waits), its help link and small print. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Buttons(ui: Setup.Ui, onAction: (Setup.Action) -> Unit, onHelp: (SetupHelp.Topic) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val action = ui.action
        if (action != null) {
            Button(
                onClick = { onAction(action) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(ui.actionLabel.orEmpty(), style = MaterialTheme.typography.titleMedium) }
        } else {
            // Same height as the button, so nothing jumps when it comes back.
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
        // Always takes its room, so the button doesn't move between steps.
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            val topic = ui.help
            if (topic != null) TextButton(onClick = { onHelp(topic) }) { Text(ui.helpLabel.orEmpty()) }
        }
        if (ui.note != null) Text(
            ui.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
}
