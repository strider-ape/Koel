package com.koel.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import com.koel.app.R

/** Koel's bird and sound bars in [color], with its red eye (real koels have red eyes). */
@Composable
fun KoelMark(color: Color, modifier: Modifier = Modifier) {
    val painter = painterResource(R.drawable.ic_koel_mark)
    Canvas(modifier.aspectRatio(96f / 36f)) {
        with(painter) { draw(size, colorFilter = ColorFilter.tint(color)) }
        // The eye, in the drawable's 96 x 36 viewport: centre (20, 14), radius 3.2.
        val unit = size.width / 96f
        drawCircle(KoelRed, radius = 3.2f * unit, center = Offset(20f * unit, 14f * unit))
    }
}

val KoelRed = Color(0xFFE5484D)
