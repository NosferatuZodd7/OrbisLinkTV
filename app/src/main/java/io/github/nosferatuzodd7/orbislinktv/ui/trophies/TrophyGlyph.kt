// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.Dp
import io.github.nosferatuzodd7.orbislinktv.trophies.Grade

/**
 * A trophy's grade as a cup in its metal, redrawn from the PC app's own TrophyGlyph.qml (not the console's icons). Here
 * each grade also has its own outline, so it does not hang on the colour: platinum a cup under a star, gold a cup with
 * handles, silver a goblet without them, bronze a low bowl. [dim]: not earned. Decorative: the grade is always in words
 * beside it.
 */
@Composable
internal fun TrophyGlyph(grade: Grade, size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    Spacer(
        modifier.size(size).drawWithCache {
            val shape = Shapes.getValue(grade)
            val body = addPathNodes(shape.body + FOOT).toPath()
            val handles = shape.handles?.let { addPathNodes(it).toPath() }
            val (light, base, dark) = shape.metal
            val metal = Brush.horizontalGradient(0f to base, 0.28f to light, 0.55f to base, 1f to dark, startX = 5f, endX = 19f)
            val alpha = if (dim) 0.45f else 1f
            onDrawBehind {
                scale(this.size.width / 24f, pivot = Offset.Zero) {
                    handles?.let { drawPath(it, metal, alpha, Stroke(1.5f)) }
                    drawPath(body, metal, alpha)
                }
            }
        },
    )
}

/** On a 24×24 grid. [metal]: light, base, dark. */
private class Shape(val metal: Triple<Color, Color, Color>, val body: String, val handles: String? = null)

private const val FOOT = " M8.4 18.2H15.6L16.4 20.2H7.6Z M6.8 20.2H17.2V22H6.8Z"

private val Shapes = mapOf(
    Grade.PLATINUM to Shape(
        Triple(Color(0xFFE9F8FF), Color(0xFF75CFFF), Color(0xFF3D7FB5)),
        "M12 0L13.1 2.4L15.6 3.5L13.1 4.6L12 7L10.9 4.6L8.4 3.5L10.9 2.4Z M5.6 8.2H18.4V11.2Q18.2 15.6 12 16Q5.8 15.6 5.6 11.2Z M11 15.6H13V18.2H11Z",
        "M6 9.2A2.1 2.1 0 0 0 6 13.4 M18 9.2A2.1 2.1 0 0 1 18 13.4",
    ),
    Grade.GOLD to Shape(
        Triple(Color(0xFFFFE7A3), Color(0xFFE8B64D), Color(0xFF9A6A1C)),
        "M5.6 3H18.4V8.6Q18.2 14.6 12 15Q5.8 14.6 5.6 8.6Z M11 14.6H13V18.2H11Z",
        "M6 4.4A2.6 2.6 0 0 0 6 9.6 M18 4.4A2.6 2.6 0 0 1 18 9.6",
    ),
    Grade.SILVER to Shape(
        Triple(Color(0xFFF4F7FC), Color(0xFFBEC7D8), Color(0xFF77819A)),
        "M7.4 3H16.6V8.6Q16.4 13.6 12 14Q7.6 13.6 7.4 8.6Z M11 13.6H13V18.2H11Z",
    ),
    Grade.BRONZE to Shape(
        Triple(Color(0xFFF0B48C), Color(0xFFC77B50), Color(0xFF7A4127)),
        "M4.6 9H19.4Q19 15.4 12 15.8Q5 15.4 4.6 9Z M11 15.4H13V18.2H11Z",
    ),
)
