package com.koel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.koel.app.R
import com.koel.app.data.Recording

/**
 * Each caller gets their own Material shape and colour, picked from their name or number,
 * so the same person always looks the same and a list of calls doesn't look like a dialer.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val polygons by lazy {
    listOf(
        MaterialShapes.Cookie4Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Cookie7Sided,
        MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Clover8Leaf,
        MaterialShapes.Sunny, MaterialShapes.Pentagon, MaterialShapes.Gem, MaterialShapes.Flower,
        MaterialShapes.Puffy, MaterialShapes.PuffyDiamond, MaterialShapes.SoftBoom,
    )
}

/** The colours an avatar can take, from the wallpaper's palette. */
@Composable
private fun palette(seed: Int): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (Math.floorMod(seed, 3)) {
        0 -> c.primaryContainer to c.onPrimaryContainer
        1 -> c.secondaryContainer to c.onSecondaryContainer
        else -> c.tertiaryContainer to c.onTertiaryContainer
    }
}

/**
 * The caller's avatar. [turn] is the shape's angle in degrees: only the shape turns, so the
 * letter stays upright whatever angle it stops at.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CallerAvatar(r: Recording, size: Dp, modifier: Modifier = Modifier, turn: () -> Float = { 0f }) {
    val seed = remember(r.name, r.number) { (r.name ?: r.number ?: "").hashCode() }
    val (background, content) = palette(seed / 7)
    val initial = remember(r.name) { CallText.initial(r.name) }
    val shape = polygons[Math.floorMod(seed, polygons.size)].toShape()
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        // Read in the layer, so turning redraws the shape without recomposing the avatar.
        Box(Modifier.matchParentSize().graphicsLayer { rotationZ = turn() }.background(background, shape))
        if (initial != null) {
            Text(
                initial,
                color = content,
                style = TextStyle(fontSize = (size.value * 0.4f).sp, fontWeight = MaterialTheme.typography.titleLarge.fontWeight),
                maxLines = 1,
            )
        } else {
            Icon(painterResource(R.drawable.ic_call), contentDescription = null, tint = content, modifier = Modifier.size(size * 0.42f))
        }
    }
}
