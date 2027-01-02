// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Matrix
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import io.github.nosferatuzodd7.orbislinktv.R

/** The share of the screen's height the bottom scrim covers. */
private const val BOTTOM_SCRIM = 0.45f

/** How far the top bar's scrim reaches. */
val TopScrimHeight = 120.dp

/**
 * The backdrop's black scrims, baked as dithered tiles (scripts/make-scrims.py) so the dark ramps do not band: from the
 * left for the hero, from the bottom, and under the top bar. Drawn once into their own layer, over whatever backdrop:
 * with Orbit's video in its SurfaceView, nothing here is drawn again for each video frame.
 */
@Composable
fun Scrims(modifier: Modifier = Modifier) {
    val left = ImageBitmap.imageResource(R.drawable.scrim_left)
    val bottom = ImageBitmap.imageResource(R.drawable.scrim_bottom)
    val top = ImageBitmap.imageResource(R.drawable.scrim_top)
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val bottomTop = size.height * (1 - BOTTOM_SCRIM)
                val topHeight = TopScrimHeight.toPx()
                // Each tile is stretched along its ramp and repeated 1:1 across it, so the dither keeps its grain.
                val leftBrush = tile(left, size.width / left.width, 1f, 0f, horizontal = true)
                val bottomBrush = tile(bottom, 1f, size.height * BOTTOM_SCRIM / bottom.height, bottomTop, horizontal = false)
                val topBrush = tile(top, 1f, topHeight / top.height, 0f, horizontal = false)
                onDrawBehind {
                    drawRect(leftBrush, Offset.Zero, Size(size.width * 0.75f, size.height)) // the ramp is 0 from 75% on
                    drawRect(bottomBrush, Offset(0f, bottomTop), Size(size.width, size.height - bottomTop))
                    drawRect(topBrush, Offset.Zero, Size(size.width, topHeight))
                }
            },
    )
}

/**
 * Fades the bottom [height] of a scrolling page into black, so a line cut by the edge of the screen never shows cut
 * mid-glyph. A black overlay, not a mask: below it the bottom scrim is already near black, and a mask would need an
 * offscreen layer that clips a focused control's ring at the sides. In a theme, whose backdrop has light there, it is a mask all the same.
 */
@Composable
fun Modifier.fadeBottomEdge(height: Dp = 48.dp): Modifier {
    val mask = OrbisTheme.appearance.theme != Theme.Premiere
    return drawWithContent {
        val h = height.toPx()
        edge(mask, { true }, Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = size.height - h, endY = size.height), size.height - h, h)
    }
}

/** The same fade, 32 dp at the top, while [shown] (read when drawing): a list scrolled under its top edge. */
@Composable
fun Modifier.fadeTopEdge(height: Dp = 32.dp, shown: () -> Boolean): Modifier {
    val mask = OrbisTheme.appearance.theme != Theme.Premiere
    return drawWithContent { edge(mask, shown, Brush.verticalGradient(listOf(Color.Black, Color.Transparent), endY = height.toPx()), 0f, height.toPx()) }
}

private fun ContentDrawScope.edge(mask: Boolean, shown: () -> Boolean, fade: Brush, top: Float, height: Float) {
    if (!shown()) return drawContent()
    val side = if (mask) 24.dp.toPx() else 0f // for a focused control's ring and growth
    if (mask) drawContext.canvas.saveLayer(Rect(-side, -side, size.width + side, size.height), Paint())
    drawContent()
    drawRect(fade, Offset(-side, top), Size(size.width + 2 * side, height), blendMode = if (mask) BlendMode.DstOut else BlendMode.SrcOver)
    if (mask) drawContext.canvas.restore()
}

private fun tile(image: ImageBitmap, scaleX: Float, scaleY: Float, offsetY: Float, horizontal: Boolean): ShaderBrush {
    val shader = ImageShader(
        image,
        tileModeX = if (horizontal) TileMode.Clamp else TileMode.Repeated,
        tileModeY = if (horizontal) TileMode.Repeated else TileMode.Clamp,
    )
    shader.setLocalMatrix(Matrix().apply { setScale(scaleX, scaleY); postTranslate(0f, offsetY) })
    return ShaderBrush(shader)
}
