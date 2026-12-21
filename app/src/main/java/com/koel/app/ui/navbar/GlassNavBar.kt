package com.koel.app.ui.navbar

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/** One place in the bar. */
class NavTab(@DrawableRes val icon: Int, val label: String)

/** Room on either side of the tabs, inside the pill. */
private val SidePadding = 12.dp

/**
 * Koel's bottom bar: a floating pill of glass over the screens, which shows them blurred and
 * bent at its rim ([backdrop] is what is behind it). Pressed, it swells and leans after the
 * finger; the chosen tab has a glow and a lit rim in the accent colour that spring after it.
 */
@Composable
fun GlassNavBar(
    tabs: List<NavTab>,
    selected: Int,
    backdrop: Backdrop,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
    val scope = rememberCoroutineScope()
    val highlight = remember(scope, accent) { InteractiveHighlight(scope, accent.copy(alpha = 0.75f)) }
    // The glow and the rim travel between tabs on a soft spring that overshoots a little.
    val at by animateFloatAsState(
        selected.toFloat(),
        spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow),
        label = "tab",
    )
    val glow by animateColorAsState(accent, spring(stiffness = Spring.StiffnessLow), label = "glow")

    Box(
        modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(6.dp.toPx())
                    lens(24.dp.toPx(), 32.dp.toPx())
                },
                layerBlock = { highlight.stretch(this) },
                onDrawSurface = { drawRect(surface) },
            )
            .then(highlight.modifier)
            // Also keeps a tap on the glass beside the tabs from reaching the screen under it.
            .then(highlight.gestureModifier)
            .height(64.dp),
    ) {
        Tabs(tabs, selected, onSelect)

        // Where the chosen tab is: its left edge and width, in pixels.
        fun tabSpan(width: Float, side: Float): Pair<Float, Float> {
            val tab = (width - 2 * side) / tabs.size
            return side + tab * at to tab
        }

        Canvas(
            Modifier.matchParentSize()
                .clip(CircleShape)
                .blur(50.dp, BlurredEdgeTreatment.Unbounded),
        ) {
            val (left, tab) = tabSpan(size.width, SidePadding.toPx())
            drawCircle(
                glow.copy(alpha = 0.6f),
                radius = size.height / 2,
                center = Offset(left + tab / 2, size.height / 2),
            )
        }

        Canvas(Modifier.matchParentSize().clip(CircleShape)) {
            val (left, tab) = tabSpan(size.width, SidePadding.toPx())
            val r = size.height / 2
            // The lower half of the pill's outline, lit only under the chosen tab.
            val rim = Path().apply {
                moveTo(0f, r)
                arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, -90f, false)
                lineTo(size.width - r, size.height)
                arcTo(Rect(size.width - 2 * r, 0f, size.width, 2 * r), 90f, -90f, false)
            }
            drawPath(
                rim,
                Brush.horizontalGradient(
                    listOf(Color.Transparent, glow, glow, Color.Transparent),
                    startX = left,
                    endX = left + tab,
                ),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

/**
 * The tabs, all as wide as the widest one needs, and together at most 70% of the room there
 * is: names that don't fit are cut short.
 */
@Composable
private fun Tabs(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Layout(
            content = { tabs.forEachIndexed { i, tab -> Tab(tab, i == selected) { onSelect(i) } } },
            modifier = Modifier.padding(horizontal = SidePadding),
        ) { measurables, constraints ->
            val height = constraints.maxHeight
            val widest = measurables.maxOf { it.maxIntrinsicWidth(height) }
            val each = minOf(widest * tabs.size, (constraints.maxWidth * 0.7f).toInt()) / tabs.size
            val placeables = measurables.map { it.measure(Constraints.fixed(each, height)) }
            layout(each * tabs.size, height) {
                placeables.forEachIndexed { i, p -> p.place(i * each, 0) }
            }
        }
    }
}

@Composable
private fun Tab(tab: NavTab, selected: Boolean, onClick: () -> Unit) {
    val alpha by animateFloatAsState(if (selected) 1f else 0.35f, label = "alpha")
    val scale by animateFloatAsState(
        if (selected) 1f else 0.98f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow, visibilityThreshold = 0.000001f),
        label = "scale",
    )
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .fillMaxHeight()
            .selectable(selected, interactionSource = null, indication = null, role = Role.Tab) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }
            .padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(tab.icon), contentDescription = null)
        Text(
            tab.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
