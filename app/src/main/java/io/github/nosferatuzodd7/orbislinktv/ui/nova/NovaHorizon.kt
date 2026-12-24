// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.animation.ValueAnimator
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import kotlin.math.asin
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Whether the cable is moving, for tests. */
internal val CableMoves = SemanticsPropertyKey<Boolean>("CableMoves")

/** From the row's lower edge: the arc's highest point, and all the room its two ends take. */
internal val HorizonPeak = 16.dp
internal val HorizonRoom = 73.dp

/** How far over the arc its glow reaches. */
internal val AirHeight = 160.dp
private val Sag = 28.dp
private val EndSize = 40.dp
private val EndGap = 10.dp

/**
 * The cable's line, [width] px across the whole screen: a piece of one very large circle that falls [sag] px from the
 * middle to the page's margins (9/20 of the width away).
 */
internal class Arc(val width: Float, sag: Float) {
    val radius = (width * width * 0.2025f + sag * sag) / (2 * sag)

    /** How far under its highest point the line is at [x]. */
    fun drop(x: Float) = radius - sqrt(radius * radius - (x - width / 2) * (x - width / 2))
    fun degrees(x: Float) = 270f + Math.toDegrees(asin((x - width / 2) / radius).toDouble()).toFloat()
}

internal fun NovaPanelState.tint(c: OrbisColors) = when (this) {
    NovaPanelState.Connected -> c.ok
    NovaPanelState.NotConnected -> Color(0xFFC9CDD6)
    NovaPanelState.Working -> Color(0xFFDDE6FF)
    NovaPanelState.NoAnswer -> c.warn
    NovaPanelState.Failed -> c.error
}

/** The glow by the distance to the line, in dp. No more than 8 stops: past that Android's GPU gradients turn into a coarse 256-texel strip. */
internal val AirStops = listOf(-45f to 0f, -14f to 0.16f, -3f to 0.4f, 0f to 0.6f, 12f to 0.27f, 30f to 0.13f, 70f to 0.045f, 150f to 0f)

/** The glow along the [width], between the two ends [from] and [to], in px; [dp] is one. */
internal fun NovaPanelState.airAlong(from: Float, to: Float, width: Float, dp: Float, moves: Boolean): List<Pair<Float, Float>> {
    val cut = from + (to - from) * CUT
    val head = from + (to - from) * REST
    return when (this) {
        NovaPanelState.Connected -> listOf(0f to 0.2f, from to 0.55f, width * 0.45f to 1f, to - 120 * dp to 0.75f, to to 0.4f, width to 0.2f)
        NovaPanelState.NotConnected -> listOf(0f to 0.11f, width to 0.11f)
        NovaPanelState.NoAnswer, NovaPanelState.Failed ->
            listOf(0f to 0f, cut - 30 * dp to 0.04f, cut + 60 * dp to 0.56f, width * 0.6f to 0.68f, to - 120 * dp to 0.56f, to to 0.32f, width to 0.16f)
        NovaPanelState.Working ->
            if (moves) listOf(0f to 0.12f, from to 0.24f, to to 0.24f, width to 0.12f) // even, for a light that goes by
            else listOf(0f to 0.1f, head - 60 * dp to 0.24f, head to 0.95f, head + (to - from) * TAIL to 0.38f, width to 0.14f)
    }
}

/** Where the line breaks, where the light rests, and how long its trail is, as shares of the line. */
private const val CUT = 0.16f
private const val REST = 0.46f
private const val TAIL = 0.34f

internal val GroundTop = Color(0xFF07080A).copy(alpha = 0.86f)
internal val GroundDeep = Color(0xFF050506).copy(alpha = 0.96f)
internal val GroundDepth = 90.dp

/** [origin]: where on the screen the canvas now begins. */
private fun DrawScope.line(arc: Arc, peak: Float, from: Float, to: Float, brush: Brush, width: Float, effect: PathEffect? = null, origin: Float = 0f) {
    val start = arc.degrees(from)
    drawArc(brush, start, arc.degrees(to) - start, false, Offset(arc.width / 2 - arc.radius - origin, peak), Size(arc.radius * 2, arc.radius * 2), style = Stroke(width, cap = StrokeCap.Round, pathEffect = effect))
}

/**
 * The cable as a horizon of light across the page: the console named at its left end, this TV at its right, both as far
 * from their side as the longer of the names asks, so they are at one height. It says the state by its shape too: whole
 * when connected, broken near the console when NOVA is silent, crossed out there after an error, dashed while there is
 * none. Its glow has no blur, and all that stands still is one layer, drawn once. Only while something is done does a
 * light go along it, from the TV to the console, and only on a page in front, with the system's animations and the
 * app's motion on; else it rests near the middle. TalkBack does not hear it: the state is said in words.
 *
 * As wide as the screen, [side] px from its edges to the page's margins; [ground] is how far under the row it goes on dark.
 */
@Composable
internal fun NovaHorizon(state: NovaPanelState, name: String, kind: String, tv: String, side: Int, ground: Int) {
    val c = OrbisTheme.colors
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val moves = state == NovaPanelState.Working && inFront && remember(inFront) { ValueAnimator.areAnimatorsEnabled() } && OrbisTheme.appearance.motion != Motion.Off
    val light = if (moves) rememberInfiniteTransition(label = "cable").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "light") else null
    var reach by remember { mutableFloatStateOf(0f) } // from the screen's side to a circle's centre
    val tint = state.tint(c)
    val quiet = Color.White.copy(alpha = 0.5f)
    Layout(
        modifier = Modifier.semantics(mergeDescendants = true) { hideFromAccessibility(); this[CableMoves] = moves },
        content = {
            Spacer(
                Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
                    val dp = 1.dp.toPx()
                    val arc = Arc(size.width, Sag.toPx())
                    val peak = AirHeight.toPx()
                    val from = reach + EndSize.toPx() / 2 - dp
                    val to = size.width - from
                    val cut = from + (to - from) * CUT
                    val glowTo = arc.radius + AirStops.last().first * dp
                    val along = state.airAlong(from, to, size.width, dp, moves)
                    val glow = ShaderBrush(
                        ComposeShader(
                            RadialGradientShader(
                                Offset(size.width / 2, peak + arc.radius), glowTo,
                                AirStops.map { tint.copy(alpha = it.second) }, AirStops.map { (arc.radius + it.first * dp) / glowTo },
                            ),
                            LinearGradientShader(Offset.Zero, Offset(size.width, 0f), along.map { Color.White.copy(alpha = it.second) }, along.map { it.first / size.width }),
                            PorterDuff.Mode.DST_IN,
                        ),
                    )
                    val under = Path().apply {
                        arcTo(Rect(Offset(size.width / 2, peak + arc.radius), arc.radius), arc.degrees(0f), arc.degrees(size.width) - arc.degrees(0f), true)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    val dark = Brush.verticalGradient(listOf(GroundTop, GroundDeep), peak, peak + GroundDepth.toPx())
                    onDrawBehind {
                        fun whole(start: Float) {
                            line(arc, peak, start, to, SolidColor(tint.copy(alpha = 0.05f)), 11 * dp)
                            line(arc, peak, start, to, SolidColor(tint.copy(alpha = 0.12f)), 7 * dp)
                            line(arc, peak, start, to, SolidColor(tint), 3.6f * dp)
                        }
                        // As many dashes as fit, with one at each end.
                        fun dashes(end: Float, color: Color) {
                            val start = from + 12 * dp
                            val gaps = ((end - start - 10 * dp) / (20 * dp)).roundToInt().coerceAtLeast(1)
                            line(arc, peak, start, end, SolidColor(color), 4 * dp, PathEffect.dashPathEffect(floatArrayOf(10 * dp, (end - start - 10 * dp) / gaps - 10 * dp)))
                        }
                        fun slash(x: Float, lean: Float, high: Float) = with(peak + arc.drop(x)) {
                            drawLine(tint, Offset(x - lean * dp, this + high * dp), Offset(x + lean * dp, this - high * dp), 3 * dp, StrokeCap.Round)
                        }
                        drawPath(under, dark)
                        drawRect(glow, size = Size(size.width, peak + 80 * dp))
                        when (state) {
                            NovaPanelState.Connected -> { whole(from); line(arc, peak, from, to, SolidColor(NearWhite), 1.4f * dp) }
                            NovaPanelState.NotConnected -> dashes(to - 12 * dp, Color.White.copy(alpha = 0.45f))
                            NovaPanelState.NoAnswer -> { dashes(cut - 18 * dp, quiet); slash(cut, 3f, 9f); slash(cut + 8 * dp, 3f, 9f); whole(cut + 24 * dp) }
                            NovaPanelState.Failed -> { dashes(cut - 18 * dp, tint); slash(cut + 3 * dp, 8f, 8f); slash(cut + 3 * dp, -8f, 8f); whole(cut + 28 * dp) }
                            NovaPanelState.Working -> line(arc, peak, from, to, SolidColor(Color.White.copy(alpha = 0.34f)), 4 * dp)
                        }
                    }
                },
            )
            Spacer(
                Modifier.graphicsLayer().drawWithCache {
                    if (state != NovaPanelState.Working) return@drawWithCache onDrawBehind {}
                    val dp = 1.dp.toPx()
                    val arc = Arc(size.width, Sag.toPx())
                    val peak = AirHeight.toPx()
                    val from = reach + EndSize.toPx() / 2 - dp
                    val to = size.width - from
                    val trail = (to - from) * TAIL
                    // From x = 0, and the canvas goes with the light: no shader is made anew for a frame.
                    val fade = Brush.horizontalGradient(0f to Color.White, 0.25f to tint.copy(alpha = 0.85f), 1f to tint.copy(alpha = 0f), startX = 0f, endX = trail)
                    val halo = Brush.radialGradient(0f to Color.White.copy(alpha = 0.8f), 0.3f to tint.copy(alpha = 0.3f), 1f to tint.copy(alpha = 0f), center = Offset.Zero, radius = 30 * dp)
                    onDrawBehind {
                        // All of it goes into the console before the next one leaves the TV.
                        val head = if (light == null) from + (to - from) * REST else to - (to - from + trail) * light.value
                        val start = maxOf(head, from)
                        val end = minOf(head + trail, to)
                        if (end > start) translate(left = head) { line(arc, peak, start, end, fade, 5 * dp, origin = head) }
                        if (head >= from) translate(head, peak + arc.drop(head)) {
                            drawCircle(halo, 30 * dp, Offset.Zero)
                            drawCircle(Color.White, 4 * dp, Offset.Zero)
                        }
                    }
                },
            )
            EndName(name, TextAlign.Start)
            End(if (state == NovaPanelState.Connected) c.ok else if (state == NovaPanelState.Working) Color.White else quiet) {
                Text(kind, style = MaterialTheme.typography.labelSmall.copy(fontSize = with(LocalDensity.current) { 14.dp.toSp() }, fontWeight = FontWeight.SemiBold)) // its circle does not grow with the text
            }
            End(if (state == NovaPanelState.Connected) c.ok else if (state == NovaPanelState.Working) Color.White else if (state == NovaPanelState.NotConnected) quiet else Color.White.copy(alpha = 0.86f)) {
                Icon(OrbisIcons.Tv, contentDescription = null, Modifier.size(20.dp))
            }
            EndName(tv, TextAlign.End)
        },
    ) { (still, running, console, consoleEnd, tvEnd, tvName), constraints ->
        val width = constraints.maxWidth
        val air = AirHeight.roundToPx()
        val room = HorizonRoom.roundToPx()
        val names = listOf(console, tvName).map { it.measure(Constraints()) }
        val ends = listOf(consoleEnd, tvEnd).map { it.measure(Constraints()) }
        val at = side + names.maxOf { it.width } + EndGap.roundToPx() + ends[0].width / 2
        reach = at.toFloat()
        val drop = Arc(width.toFloat(), Sag.toPx()).drop(reach).roundToInt()
        val peak = maxOf(HorizonPeak.roundToPx(), names.maxOf { it.height } / 2 - drop) // lower for a long name in large text
        val y = peak + drop
        val picture = still.measure(Constraints.fixed(width, air - peak + ground))
        val glide = running.measure(Constraints.fixed(width, air + room))
        layout(width, room) {
            picture.place(0, peak - air)
            glide.place(0, peak - air)
            names[0].place(side, y - names[0].height / 2)
            ends[0].place(at - ends[0].width / 2, y - ends[0].height / 2)
            ends[1].place(width - at - ends[1].width / 2, y - ends[1].height / 2)
            names[1].place(width - side - names[1].width, y - names[1].height / 2)
        }
    }
}

private operator fun <T> List<T>.component6() = this[5]

private val NearWhite = Color(0xFFE9FFF4).copy(alpha = 0.9f)

@Composable
private fun EndName(name: String, align: TextAlign) =
    Text(name, Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, lineHeight = MaterialTheme.typography.bodyLarge.fontSize * 1.2f), textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis)

private val EndFill = Color(0xFF0B0C0E)

@Composable
private fun End(ring: Color, content: @Composable () -> Unit) =
    Box(Modifier.size(EndSize).semantics { this[Underlay] = listOf(EndFill) }.background(EndFill, CircleShape).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) { content() }
