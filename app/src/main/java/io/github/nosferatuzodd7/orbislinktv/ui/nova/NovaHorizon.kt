// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.animation.ValueAnimator
import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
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
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DotShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mark
import io.github.nosferatuzodd7.orbislinktv.ui.theme.square
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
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
    NovaPanelState.NotConnected -> if (c.own) Color(0xFFC9CDD6) else c.textMuted
    NovaPanelState.Working -> if (c.own) Color(0xFFDDE6FF) else c.text
    NovaPanelState.NoAnswer -> c.warn
    NovaPanelState.Failed -> c.error
}

/** The glow by the distance to the line, in dp. No more than 8 stops: past that Android's GPU gradients turn into a coarse 256-texel strip. */
internal val AirStops = listOf(-45f to 0f, -14f to 0.16f, -3f to 0.4f, 0f to 0.6f, 12f to 0.27f, 30f to 0.13f, 70f to 0.045f, 150f to 0f)

/** The glow along the [width], between the two ends [from] and [to], in px; [dp] is one. */
internal fun NovaPanelState.airAlong(from: Float, to: Float, width: Float, dp: Float): List<Pair<Float, Float>> {
    val cut = from + (to - from) * CUT
    return when (this) {
        NovaPanelState.Connected -> listOf(0f to 0.2f, from to 0.55f, width * 0.45f to 1f, to - 120 * dp to 0.75f, to to 0.4f, width to 0.2f)
        NovaPanelState.NotConnected -> listOf(0f to 0.11f, width to 0.11f)
        NovaPanelState.NoAnswer, NovaPanelState.Failed ->
            listOf(0f to 0f, cut - 30 * dp to 0.04f, cut + 60 * dp to 0.56f, width * 0.6f to 0.68f, to - 120 * dp to 0.56f, to to 0.32f, width to 0.16f)
        NovaPanelState.Working -> listOf(0f to 0.1f, width * 0.5f to 0.28f, width to 0.14f) // even: a light goes by with its own
    }
}

/** Where the line breaks, and how long the trail of what is sent is, as shares of the line. */
internal const val CUT = 0.16f
private const val TAIL = 0.34f

internal val GroundTop = Color(0xFF07080A).copy(alpha = 0.86f)
internal val GroundDeep = Color(0xFF050506).copy(alpha = 0.96f)
internal val GroundDepth = 90.dp

/** What is painted along the line, from [from] to [to]; [peak] is where its highest point is in the picture. */
private fun DrawScope.line(arc: Arc, peak: Float, from: Float, to: Float, brush: Brush, stroke: Stroke) {
    val start = arc.degrees(from)
    drawArc(brush, start, arc.degrees(to) - start, false, Offset(arc.width / 2 - arc.radius, peak), Size(arc.radius * 2, arc.radius * 2), style = stroke)
}

/** The light of the arc in [tint], by the distance to it, kept only as much as [along] says from [start] to [end]. */
private fun air(arc: Arc, peak: Float, dp: Float, tint: Color, start: Float, end: Float, along: List<Pair<Float, Float>>): Brush {
    val farthest = arc.radius + AirStops.last().first * dp
    return ShaderBrush(
        ComposeShader(
            RadialGradientShader(Offset(arc.width / 2, peak + arc.radius), farthest, AirStops.map { tint.copy(alpha = it.second) }, AirStops.map { (arc.radius + it.first * dp) / farthest }),
            LinearGradientShader(Offset(start, 0f), Offset(end, 0f), along.map { Color.White.copy(alpha = it.second) }, along.map { (it.first - start) / (end - start) }),
            PorterDuff.Mode.DST_IN,
        ),
    )
}

/** How a wave shows across its half width, and so its glow; as few stops as [AirStops]. */
internal val Bell = (-3..3).map { it / 3f to cos(it * PI.toFloat() / 6).pow(2) }

/** How far to each side a moving light's glow goes, and how strong it is: for a wave, and for what is sent. */
internal val WaveAir = 170.dp to 0.8f
internal val SentAir = 210.dp to 0.85f

/**
 * The cable as a horizon of light across the page: the console named at its left end, this TV at its right, both as far
 * from their side as the longer of the names asks, so they are at one height. It says the state by its shape too: whole
 * when connected, broken near the console when NOVA is silent, crossed out there after an error, dashed while there is
 * none; a bead on it is what waits. Its glow has no blur, and each still picture is one layer, drawn once; two of them
 * only while one gives its place to the other. What moves ([CableFilm]) does so only on a page in front, with the
 * system's animations and the app's motion on; else the state is shown at rest. TalkBack does not hear it: the state is
 * said in words.
 *
 * As wide as the screen, [side] px from its edges to the page's margins; [ground] is how far under the row it goes on
 * dark. [readings]: a wave for each answer. [covered]: under a sheet, and so still.
 */
@Composable
internal fun NovaHorizon(cable: Cable, readings: Int, covered: Boolean, name: String, address: String, kind: String, tv: String, side: Int, ground: Int) {
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val moves = inFront && !covered && remember(inFront) { ValueAnimator.areAnimatorsEnabled() } && OrbisTheme.appearance.motion != Motion.Off
    val target by rememberUpdatedState(cable)
    val answers by rememberUpdatedState(readings)
    val film = remember { CableFilm(cable) }
    if (moves) LaunchedEffect(film) { film.play({ target }, { answers }) }
    val passage = if (moves) film.passage else still(cable)
    val time = { if (moves) film.time else 0f }
    var reach by remember { mutableFloatStateOf(0f) } // from the screen's side to a circle's centre
    Layout(
        modifier = Modifier.semantics(mergeDescendants = true) { hideFromAccessibility(); this[CableMoves] = moves && film.moving },
        content = {
            Box {
                Spacer(
                    Modifier.fillMaxSize().drawWithCache {
                        val arc = Arc(size.width, Sag.toPx())
                        val peak = AirHeight.toPx()
                        val under = Path().apply {
                            arcTo(Rect(Offset(size.width / 2, peak + arc.radius), arc.radius), arc.degrees(0f), arc.degrees(size.width) - arc.degrees(0f), true)
                            lineTo(size.width, size.height)
                            lineTo(0f, size.height)
                            close()
                        }
                        val dark = Brush.verticalGradient(listOf(GroundTop, GroundDeep), peak, peak + GroundDepth.toPx())
                        onDrawBehind { drawPath(under, dark) }
                    },
                )
                val states = listOfNotNull(passage.was?.state, passage.now.state).distinct()
                for (state in states) key(state) { Glow(state, reach) { passage.glow(state, time()) } }
                if (passage.celebratesAt != null) Glow(NovaPanelState.Connected, reach) { passage.swell(time()) }
                for (state in states) key(state) { Line(state, reach, passage, time) }
                Lights(passage, reach, time)
            }
            EndName(name, TextAlign.Start, address)
            End(ring(passage.now, false, moves, passage.atConsole)) {
                Text(kind, style = MaterialTheme.typography.labelSmall.copy(fontSize = with(LocalDensity.current) { 14.dp.toSp() }, fontWeight = FontWeight.SemiBold)) // its circle does not grow with the text
            }
            End(ring(passage.now, true, moves, passage.atTv)) { Icon(OrbisIcons.Tv, contentDescription = null, Modifier.size(20.dp)) }
            EndName(tv, TextAlign.End)
        },
    ) { (scene, console, consoleEnd, tvEnd, tvName), constraints ->
        val width = constraints.maxWidth
        val air = AirHeight.roundToPx()
        val names = listOf(console, tvName).map { it.measure(Constraints()) }
        val ends = listOf(consoleEnd, tvEnd).map { it.measure(Constraints()) }
        val at = side + names.maxOf { it.width } + EndGap.roundToPx() + ends[0].width / 2
        reach = at.toFloat()
        val drop = Arc(width.toFloat(), Sag.toPx()).drop(reach).roundToInt()
        val peak = maxOf(HorizonPeak.roundToPx(), names.maxOf { it.height } / 2 - drop) // lower for a long name in large text
        val y = peak + drop
        val picture = scene.measure(Constraints.fixed(width, air - peak + ground))
        layout(width, HorizonRoom.roundToPx()) {
            picture.place(0, peak - air)
            names[0].place(side, y - names[0].height / 2)
            ends[0].place(at - ends[0].width / 2, y - ends[0].height / 2)
            ends[1].place(width - at - ends[1].width / 2, y - ends[1].height / 2)
            names[1].place(width - side - names[1].width, y - names[1].height / 2)
        }
    }
}

/** The line of an end's circle; it changes as the news gets there. */
@Composable
private fun ring(cable: Cable, tv: Boolean, moves: Boolean, after: Int): Color {
    val c = OrbisTheme.colors
    val (bright, quiet) = if (c.own) Color.White to Quiet else c.text to c.textMuted
    val color = when (cable.state) {
        NovaPanelState.Connected -> c.ok
        NovaPanelState.Working -> bright
        NovaPanelState.NotConnected -> quiet
        NovaPanelState.NoAnswer, NovaPanelState.Failed -> if (tv) bright.copy(alpha = 0.86f) else quiet
    }
    return animateColorAsState(color, if (moves) tween(300, after, LinearEasing) else snap(), label = "ring").value
}

/** A strip along the arc whose picture is made once and kept: [alpha] changes only how it is shown. */
private fun Modifier.kept(alpha: () -> Float) = graphicsLayer { this.alpha = alpha(); compositingStrategy = CompositingStrategy.Offscreen }

@Composable
private fun Glow(state: NovaPanelState, reach: Float, alpha: () -> Float) {
    val tint = state.tint(OrbisTheme.colors)
    Spacer(
        Modifier.fillMaxWidth().height(AirHeight + AirDepth).kept(alpha).drawWithCache {
            val dp = 1.dp.toPx()
            val from = reach + EndSize.toPx() / 2 - dp
            val glow = air(Arc(size.width, Sag.toPx()), AirHeight.toPx(), dp, tint, 0f, size.width, state.airAlong(from, size.width - from, size.width, dp))
            onDrawBehind { drawRect(glow) }
        },
    )
}

/** Its strip is no higher than the line needs: [LineAir] over the arc's top. */
@Composable
private fun Line(state: NovaPanelState, reach: Float, passage: Passage, time: () -> Float) {
    val tint = state.tint(OrbisTheme.colors)
    val cap = if (square) StrokeCap.Square else StrokeCap.Round
    Spacer(
        Modifier
            .padding(top = AirHeight - LineAir)
            .fillMaxWidth()
            .height(LineAir * 2 + Sag)
            .drawWithContent {
                val wipe = passage.wipe ?: return@drawWithContent drawContent()
                val from = reach + EndSize.toPx() / 2 - 1.dp.toPx()
                val done = wipe.done(time())
                val x = from + (size.width - 2 * from) * if (wipe.fromConsole) done else 1f - done
                if ((state == passage.now.state) == wipe.fromConsole) clipRect(right = x) { this@drawWithContent.drawContent() } else clipRect(left = x) { this@drawWithContent.drawContent() }
            }
            .kept { passage.line(state, time()) }
            .drawWithCache {
                val dp = 1.dp.toPx()
                val arc = Arc(size.width, Sag.toPx())
                val peak = LineAir.toPx()
                val from = reach + EndSize.toPx() / 2 - dp
                val to = size.width - from
                val cut = from + (to - from) * CUT
                fun DrawScope.line(start: Float, end: Float, color: Color, width: Float, effect: PathEffect? = null) = line(arc, peak, start, end, SolidColor(color), Stroke(width, cap = cap, pathEffect = effect))
                fun DrawScope.whole(start: Float) {
                    line(start, to, tint.copy(alpha = 0.05f), 11 * dp)
                    line(start, to, tint.copy(alpha = 0.12f), 7 * dp)
                    line(start, to, tint, 3.6f * dp)
                }
                // As many dashes as fit, with one at each end.
                fun DrawScope.dashes(end: Float, color: Color) {
                    val start = from + 12 * dp
                    val gaps = ((end - start - 10 * dp) / (20 * dp)).roundToInt().coerceAtLeast(1)
                    line(start, end, color, 4 * dp, PathEffect.dashPathEffect(floatArrayOf(10 * dp, (end - start - 10 * dp) / gaps - 10 * dp)))
                }
                fun DrawScope.slash(x: Float, lean: Float, high: Float) = with(peak + arc.drop(x)) {
                    drawLine(tint, Offset(x - lean * dp, this + high * dp), Offset(x + lean * dp, this - high * dp), 3 * dp, cap)
                }
                onDrawBehind {
                    when (state) {
                        NovaPanelState.Connected -> { whole(from); line(from, to, NearWhite, 1.4f * dp) }
                        NovaPanelState.NotConnected -> dashes(to - 12 * dp, Color.White.copy(alpha = 0.45f))
                        NovaPanelState.NoAnswer -> { dashes(cut - 18 * dp, Quiet); slash(cut, 3f, 9f); slash(cut + 8 * dp, 3f, 9f); whole(cut + 24 * dp) }
                        NovaPanelState.Failed -> { dashes(cut - 18 * dp, tint); slash(cut + 3 * dp, 8f, 8f); slash(cut + 3 * dp, -8f, 8f); whole(cut + 28 * dp) }
                        NovaPanelState.Working -> line(from, to, Color.White.copy(alpha = 0.34f), 4 * dp)
                    }
                }
            },
    )
}

private val LineAir = 14.dp

/** Under the arc's top, as far as its glow goes at the page's margins. */
private val AirDepth = 80.dp

/** What goes along the cable, each made at the arc's top and turned about its centre to where it is: nothing is made anew for a frame. */
@Composable
private fun Lights(passage: Passage, reach: Float, time: () -> Float) {
    val c = OrbisTheme.colors
    val square = square
    val sent = NovaPanelState.Working.tint(c)
    val now by rememberUpdatedState(passage)
    val clock by rememberUpdatedState(time)
    Spacer(
        Modifier.fillMaxWidth().height(AirHeight + AirDepth).graphicsLayer().drawWithCache {
            val dp = 1.dp.toPx()
            val arc = Arc(size.width, Sag.toPx())
            val top = Offset(size.width / 2, AirHeight.toPx())
            val from = reach + EndSize.toPx() / 2 - dp
            val to = size.width - from
            // What does not get through ends at the break.
            val broken = from + (to - from) * CUT + 24 * dp
            fun halo(tint: Color, air: Pair<Dp, Float>): DrawScope.(Float) -> Unit {
                val half = air.first.toPx()
                val glow = air(arc, top.y, dp, tint, top.x - half, top.x + half, Bell.map { (u, a) -> top.x + u * half to a * air.second })
                return { drawRect(glow, Offset(top.x - half, 0f), Size(2 * half, size.height), alpha = it) }
            }
            fun along(color: Color, most: Float) = Brush.horizontalGradient(*Bell.map { (u, a) -> (u + 1) / 2 to color.copy(alpha = a * most) }.toTypedArray(), startX = top.x - 125 * dp, endX = top.x + 125 * dp)
            fun spot(tint: Color, radius: Float, vararg stops: Pair<Float, Float>) = Brush.radialGradient(*stops.map { (at, a) -> at to tint.copy(alpha = a) }.toTypedArray(), center = top, radius = radius * dp)
            fun DrawScope.stroke(brush: Brush, end: Float, start: Float, stroke: Stroke, alpha: Float) =
                drawArc(brush, arc.degrees(start), arc.degrees(end) - arc.degrees(start), false, Offset(top.x - arc.radius, top.y), Size(arc.radius * 2, arc.radius * 2), alpha, stroke)
            fun wave(tint: Color, core: Color): Picture {
                val wide = along(tint, 0.4f)
                val thin = along(core, 1f)
                val strokes = Stroke(11 * dp, cap = StrokeCap.Round) to Stroke(4.4f * dp, cap = StrokeCap.Round)
                return Picture(halo(tint, WaveAir)) { alpha ->
                    stroke(wide, top.x + 125 * dp, top.x - 125 * dp, strokes.first, alpha)
                    stroke(thin, top.x + 125 * dp, top.x - 125 * dp, strokes.second, alpha)
                }
            }
            // A dark rim shows it on a cable of any colour.
            fun bead(color: Color, tint: Color): Picture {
                val around = spot(tint, 26f, 0f to 0.75f, 0.4f to 0.28f, 1f to 0f)
                return Picture(null) {
                    drawCircle(around, 26 * dp, top, it)
                    mark(square, c.endFill, 9 * dp, top, it)
                    mark(square, color, 6 * dp, top, it)
                }
            }
            fun sending(): Picture {
                val trail = (to - from) * TAIL
                val fade = Brush.horizontalGradient(0f to Color.White, 0.25f to sent.copy(alpha = 0.85f), 1f to sent.copy(alpha = 0f), startX = top.x, endX = top.x + trail)
                val around = Brush.radialGradient(0f to Color.White.copy(alpha = 0.8f), 0.3f to sent.copy(alpha = 0.3f), 1f to sent.copy(alpha = 0f), center = top, radius = 30 * dp)
                val line = Stroke(5 * dp, cap = StrokeCap.Round)
                return Picture(halo(sent, SentAir)) {
                    stroke(fade, top.x + trail, top.x, line, it)
                    drawCircle(around, 30 * dp, top, it)
                    mark(square, Color.White, 4 * dp, top, it)
                }
            }
            val pictures = Glint.entries.associateWith {
                lazy(LazyThreadSafetyMode.NONE) {
                    when (it) {
                        Glint.Reading -> wave(c.ok, Color.White)
                        Glint.Question -> wave(sent, Color.White)
                        Glint.Unheard -> wave(c.warn, Color(0xFFFFF6E0))
                        Glint.Broken -> wave(c.error, Color(0xFFFFE9EB))
                        Glint.Sending -> sending()
                        Glint.Offer -> bead(Color.White, sent)
                        Glint.Held -> bead(c.warn, c.warn)
                    }
                }
            }
            val ringed = Stroke(2 * dp)
            onDrawBehind {
                val t = clock()
                for (light in now.lights) {
                    val alpha = light.alpha(t)
                    if (alpha <= 0f) continue
                    val at = light.place(t)
                    val picture = pictures.getValue(light.glint).value
                    val turn = arc.degrees(from + (to - from) * at.share + at.dp * dp) - 270f
                    val centre = Offset(top.x, top.y + arc.radius)
                    picture.halo?.let { rotate(turn, centre) { it(alpha) } }
                    // It comes out of one circle and goes into the other.
                    clipRect(if (light.glint == Glint.Unheard || light.glint == Glint.Broken) broken else from, right = to) { rotate(turn, centre) { picture.body(this, alpha) } }
                }
                for (tv in listOf(false, true)) {
                    val u = now.ring(tv, t)
                    if (u <= 0f || u >= 1f) continue
                    val x = if (tv) size.width - reach else reach
                    mark(square, c.ok.copy(alpha = 0.8f * (1f - u)), (20 + 7 * Land.transform(u)) * dp, Offset(x, top.y + arc.drop(x)), style = ringed)
                }
            }
        },
    )
}

/** A light's glow, not cut by the cable's ends, and the light itself; both at the arc's top, as strong as asked. */
private class Picture(val halo: (DrawScope.(Float) -> Unit)?, val body: DrawScope.(Float) -> Unit)

private val Quiet = Color.White.copy(alpha = 0.5f)

private val NearWhite = Color(0xFFE9FFF4).copy(alpha = 0.9f)

/** An [address] after the name tells two of one name apart: it is whole, on a line of its own, whatever is left for the name. */
@Composable
private fun EndName(name: String, align: TextAlign, address: String? = null) {
    val style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, lineHeight = MaterialTheme.typography.bodyLarge.fontSize * 1.2f)
    val own = name.removeSuffix(" ($address)")
    Column {
        Text(own, Modifier.widthIn(max = 140.dp), style = style, textAlign = align, maxLines = if (own == name) 2 else 1, overflow = TextOverflow.Ellipsis)
        if (own != name) Text("($address)", style = style.copied(), maxLines = 1)
    }
}

private val OrbisColors.endFill get() = if (own) Color(0xFF0B0C0E) else panel

@Composable
private fun End(ring: Color, content: @Composable () -> Unit) {
    val fill = OrbisTheme.colors.endFill
    Box(Modifier.size(EndSize).semantics { this[Underlay] = listOf(fill) }.background(fill, DotShape).border(2.dp, ring, DotShape), contentAlignment = Alignment.Center) { content() }
}
