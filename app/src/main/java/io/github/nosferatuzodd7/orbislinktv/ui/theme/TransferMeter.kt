// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.drawProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// How far a transfer is, in the look chosen in Settings (docs/design.md, "Transfers").

/**
 * [fraction] of a transfer, or null when nobody knows how much is left: then no look shows a number. [stopping]: the light
 * goes down and stays still. [name]: of what is on its way, for the tile that stands for its picture. Still unless [moves].
 */
@Composable
internal fun TransferMeter(look: TransferLook, fraction: Float?, stopping: Boolean, name: String, moves: Boolean = lightMoves(covered = false)) {
    // Merged, for the figure's own node not to take its place as a stop of a screen reader.
    val info = Modifier.semantics(mergeDescendants = true) { progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it.coerceIn(0f, 1f), 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate }
    if (look == TransferLook.Original) return Bar(fraction, info)
    // Drawn in warm white for the app's own look: a theme has its light in the accent.
    val tint = OrbisTheme.colors.run { if (own) null else accent }
    val lit = if (tint == null) info else remember(tint) { Paint().apply { colorFilter = ColorFilter.tint(tint, BlendMode.Modulate) } }.let { paint ->
        info.drawWithContent {
            drawContext.canvas.saveLayer(size.toRect().inflate(Spacing.XLarge.toPx()), paint) // the glow goes past its place
            drawContent()
            drawContext.canvas.restore()
        }
    }
    BoxWithConstraints(lit) {
        val density = LocalDensity.current
        val room = with(density) { maxWidth.toPx() }
        when (look) {
            TransferLook.Letters -> Letters(fraction?.let(::percent), stopping, moves, with(density) { min(LettersPitch.toPx().roundToInt(), room.toInt() / COLUMNS).coerceAtLeast(1) })
            // Smaller at Large, so that the amount under it is seen without scrolling the Store's sheet.
            TransferLook.Orbit -> Orbit(fraction, stopping, moves, minOf(if (OrbisTheme.uiSize == UiSize.Large) 0.66f else 1f, maxWidth / OrbitWidth, maxHeight / OrbitHeight))
            else -> Cover(fraction, stopping, moves, name)
        }
    }
}

/** Whole, and 100 only at the end. */
internal fun percent(fraction: Float): Int = (fraction * 100 + 0.001f).toInt().coerceIn(0, 100)

/**
 * The launch's bar under Play ([drawProgress]) in the content colour: filled up to [fraction], or, when nobody knows how
 * much is left, one segment crossing. As on the billboard the system's "Remove animations" takes that one away; the
 * filled bar is information and stays.
 */
@Composable
private fun Bar(fraction: Float?, modifier: Modifier) {
    val color = OrbisTheme.colors.run { if (own) text else accent }
    val square = square
    val info = Modifier.fillMaxWidth().height(Spacing.Small).then(modifier)
    if (fraction != null) return Spacer(info.drawBehind { drawProgress(color, 0f, 0f, size.width, 0f, square, fraction) })
    if (!remember { ValueAnimator.areAnimatorsEnabled() }) return
    val sweep = rememberInfiniteTransition(label = "store progress").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "bar")
    Spacer(info.drawBehind { drawProgress(color, 0f, 0f, size.width, sweep.value, square) })
}

/** "37%" in dots, its numbers [rows] tall and its sign smaller, from column 0. */
internal fun figure(percent: Int, rows: Int, glyph: (Char, Float) -> List<Dot>): List<Dot> = buildList {
    var next = 0
    for (c in "$percent%") {
        val dots = glyph(c, if (c == '%') rows * 0.585f else rows.toFloat())
        val left = dots.minOfOrNull { it.col } ?: continue // a system that draws no ink
        if (c == '%') next += rows / 12
        dots.mapTo(this) { it.copy(col = it.col - left + next) }
        next = maxOf { it.col } + 1 + max(1, rows / 14)
    }
}

/** The dots of [face], those at the edge of a stroke weaker than those in its middle: a thin sign stands back behind the number. */
internal fun softEdges(face: FloatArray) = FloatArray(face.size) { i ->
    var near = 0f
    for (y in i / COLUMNS - 1..i / COLUMNS + 1) for (x in i % COLUMNS - 1..i % COLUMNS + 1) if (y in 0 until FIGURE && x in 0 until COLUMNS) near += face[y * COLUMNS + x]
    face[i] * (0.6f + 0.4f * (near / 9).pow(1.6f))
}

/** A clock in seconds that goes [on], 30 pictures a second, and [front], which goes after its goal instead of jumping there. */
private class Pulse {
    var time by mutableFloatStateOf(0f)
    var front = Float.NaN
}

@Composable
private fun rememberPulse(on: Boolean, fraction: Float?): Pulse {
    val pulse = remember { Pulse() }
    val goal by rememberUpdatedState(fraction?.coerceIn(0f, 1f) ?: 0f)
    SideEffect { if (!on || pulse.front.isNaN()) pulse.front = goal }
    LaunchedEffect(on) {
        if (on) pictures { step ->
            pulse.front += (goal - pulse.front) * (1 - exp(-step / 0.2f))
            pulse.time += step
            true
        }
    }
    return pulse
}

/** Calls [next] 30 times a second with the seconds since the last time, until it says false. */
private suspend fun pictures(next: (Float) -> Boolean) {
    var last = 0L
    var on = true
    while (on) withInfiniteAnimationFrameNanos { now ->
        if (last == 0L) last = now
        if (now - last < 30_000_000) return@withInfiniteAnimationFrameNanos
        on = next(min(0.1f, (now - last) / 1e9f))
        last = now
    }
}

/** From 0 to 1 while it stops being so and becomes [on], at once unless it [moves]. */
@Composable
private fun turned(on: Boolean, moves: Boolean): State<Float> = animateFloatAsState(if (on) 1f else 0f, if (moves) tween(600) else snap(), label = "turned")

/** A text of dots that changes dot by dot ([DotLamp]), [strength] strong; [text] is called off the main thread. */
@Composable
private fun DotText(key: Any?, pitch: Int, strength: Float, place: Offset, moves: Boolean, modifier: Modifier, text: () -> List<Dot>) {
    val lamp = rememberDotLamp(covered = !moves)
    val at = remember { mutableStateOf(place) }.apply { value = place }
    LaunchedEffect(key, pitch, strength) { if (key == null) lamp.clear() else lamp.write(pitch, strength, at, text) }
    Spacer(modifier.semantics { if (key != null) this[LitBy] = lamp }.litBy(lamp))
}

private fun chance(x: Int, y: Int): Float = (sin(x * 127.1 + y * 311.7) * 43758.5453).let { it - floor(it) }.toFloat()

// --- Letters: figures over two rows of dots, a column for each 1%. A line of light goes down the figures, writes the
// number and runs along the rows, to push their end. ---

internal const val COLUMNS = 100
internal const val FIGURE = 28

/** Where the two rows are, under the figures. */
internal const val FOOT = 36
private val LettersPitch = 3.dp

/** Seconds from one line of light to the next; the first [FALL] of them it goes down. */
internal const val BEAT = 1.2f
private const val FALL = 0.75f

/** The light of each dot, of [rows] rows of [COLUMNS]: the two of the foot are the last. */
internal class LettersLight(private val rows: Int) {
    val now = FloatArray(COLUMNS * rows)
    val heat = FloatArray(COLUMNS * rows)
    private val foot = rows - 2

    private fun put(i: Int, light: Float, warm: Float = 0f) { now[i] = light; heat[i] = warm.coerceIn(0f, 1f) }

    /** At rest, or stopped: then [strength] says how much of the light is left. */
    fun rest(figure: FloatArray, percent: Int, strength: Float) {
        for (i in now.indices) put(i, if (i < figure.size) figure[i] * strength else if (i / COLUMNS < foot) 0f else if (i % COLUMNS < percent) min(LIT, strength) else UNLIT)
    }

    /**
     * [t] seconds into beat [beat], in which [figure] takes the place of [was]. [last] is the percent of this beat, [before]
     * and [first] those of the two before it: the light of the beat before still runs along the foot when this one starts.
     */
    fun sending(t: Float, beat: Int, was: FloatArray, figure: FloatArray, first: Int, before: Int, last: Int) {
        val line = t / FALL * FOOT
        for (i in 0 until foot * COLUMNS) {
            val y = i / COLUMNS
            val x = i % COLUMNS
            if (y >= FIGURE) {
                // A few dots of the light fall from the figures to the foot.
                val falls = figure[(FIGURE - 1) * COLUMNS + x] > 0f && chance(x, beat) <= 0.2f && y == (line + chance(beat, x) * 9 - 3).roundToInt()
                put(i, if (falls) 0.8f else 0f, 1f)
                continue
            }
            val v = (if (y <= line) figure else was)[i]
            val hot = bell((line - y) / 2.6f)
            put(i, v * (0.96f + 0.4f * hot), (if (line > y) exp((y - line) / 6) * 0.7f else 0f) - hot * 0.3f)
        }
        val old = t + BEAT - FALL
        val new = t - FALL
        var full = first.toFloat()
        if (old > 0) full = pushed(first, before, easy(old))
        if (new > 0) full = pushed(before, last, easy(new))
        foot(full, old, before * easy(old), new, last * easy(new), 1f)
    }

    /** Where a light that has gone [ran] of its way has pushed the end of the lit part, on its way from [from] to [to]. */
    private fun pushed(from: Int, to: Int, ran: Float) = if (to < from) min(from.toFloat(), to * ran) else max(from.toFloat(), to * ran)

    /** Nobody knows how much: a light comes back from the far end once a beat, over rows that stay unlit. */
    fun unknown(t: Float) = foot(0f, t + BEAT, (COLUMNS + 4) * (1 - easy(t + BEAT)), t, (COLUMNS + 4) * (1 - easy(t)), -1f)

    /** The foot lit up to column [full], with two lights in it: for how long each has run (1 s), and where it is. Its tail is behind it, [way] it goes. */
    private fun foot(full: Float, ranOld: Float, old: Float, ranNew: Float, new: Float, way: Float) {
        for (x in 0 until COLUMNS) {
            val on = x < full
            var light = if (on) LIT else UNLIT
            var warm = 0f
            for (n in 0..1) {
                val ran = if (n == 0) ranOld else ranNew
                if (ran <= 0 || ran >= 1.35f) continue
                val behind = ((if (n == 0) old else new) - x) * way
                val fade = 1 - ((ran - 1) / 0.35f).coerceIn(0f, 1f)
                val f = if (behind < 0) bell(behind / 0.8f) else exp(-behind / 9)
                if (f * fade <= 0.04f) continue
                light = max(light, if (on) LIT + 0.5f * f else f * fade)
                warm += (1 - warm) * f * fade * 0.9f
            }
            for (y in foot until rows) put(y * COLUMNS + x, light, warm)
        }
    }

    private fun easy(s: Float) = s.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private companion object {
        const val LIT = 0.82f
        const val UNLIT = 0.17f
    }
}

/** One number: its dots, and the light around them and around the foot. */
private class Face(val percent: Int, val dots: FloatArray, val around: ImageBitmap)

private class LettersLamp(private val pitch: Int, private val rows: Int, private val glyph: (Char, Float) -> List<Dot>) {
    private val light = LettersLight(rows)
    private val stamps = dotStamps(pitch)
    private val px = IntArray(COLUMNS * rows * pitch * pitch)
    private val painted = FloatArray(COLUMNS * rows * 2)
    private val bitmap = picture(px, COLUMNS * pitch)
    private val dots = bitmap.asImageBitmap()
    private var was: Face? = null
    private var now by mutableStateOf<Face?>(null)
    private var new = 1f // how much of the light around is the new number's
    private var left = 1f // of the light, once it goes down
    private var shown by mutableIntStateOf(0) // pictures painted

    private suspend fun face(percent: Int): Face = now?.takeIf { it.percent == percent } ?: withContext(Dispatchers.Default) {
        val plain = FloatArray(COLUMNS * FIGURE)
        for (d in figure(percent, FIGURE, glyph)) if (d.col < COLUMNS && d.row in -FIGURE..-1) plain[(d.row + FIGURE) * COLUMNS + d.col] = d.light
        val dots = softEdges(plain)
        Face(percent, dots, picture(glow(LettersLight(rows).apply { rest(dots, percent, 1f) }.now, COLUMNS, rows), COLUMNS + 2 * EDGE).asImageBitmap())
    }

    private fun paint() {
        for (i in light.now.indices) if (light.now[i] != painted[2 * i] || light.heat[i] != painted[2 * i + 1]) {
            painted[2 * i] = light.now[i]
            painted[2 * i + 1] = light.heat[i]
            paintDot(px, i, COLUMNS, pitch, stamps, light.now[i], light.heat[i])
        }
        bitmap.setPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        shown++
    }

    /** Shows [percent] and stays there; when it is [stopping] the light goes down first. */
    suspend fun rest(percent: Int?, stopping: Boolean, moves: Boolean) {
        val face = percent?.let { face(it) }
        now = face
        was = null
        val end = if (stopping) 0.5f else 1f
        val still = { strength: Float -> left = strength; new = if (stopping) 2 * strength - 1 else 1f; light.rest(face?.dots ?: FloatArray(0), percent ?: 0, strength); paint() }
        if (stopping && moves) animate(left, end, animationSpec = tween(400, easing = LinearEasing)) { strength, _ -> still(strength) } else still(end)
    }

    suspend fun send(percent: () -> Int) {
        if (now == null) rest(percent(), stopping = false, moves = false)
        var first = now!!.percent
        for (beat in 0..Int.MAX_VALUE) {
            val old = now!!
            val next = face(percent())
            was = old
            now = next
            beat { t -> new = (t / FALL).coerceAtMost(1f); light.sending(t, beat, old.dots, next.dots, first, old.percent, next.percent) }
            first = old.percent
        }
    }

    suspend fun wait() { while (true) beat(light::unknown) }

    private suspend fun beat(light: (Float) -> Unit) {
        var t = 0f
        left = 1f
        pictures { step -> t += step; light(min(t, BEAT)); paint(); t < BEAT }
    }

    fun DrawScope.draw() {
        if (shown == 0) return
        val edge = IntOffset(-EDGE * pitch, -EDGE * pitch)
        val all = IntSize((COLUMNS + 2 * EDGE) * pitch, (rows + 2 * EDGE) * pitch)
        was?.let { if (new < 1f) drawImage(it.around, dstOffset = edge, dstSize = all, alpha = 1 - new, filterQuality = FilterQuality.Low) }
        now?.let { drawImage(it.around, dstOffset = edge, dstSize = all, alpha = new, filterQuality = FilterQuality.Low) }
        drawImage(dots, filterQuality = FilterQuality.None)
    }
}

@Composable
private fun Letters(percent: Int?, stopping: Boolean, moves: Boolean, pitch: Int) {
    val resources = LocalResources.current
    val rows = if (percent == null) 2 else FOOT + 2
    val lamp = remember(pitch, rows) { LettersLamp(pitch, rows) { c, tall -> archivoDots(resources, c.toString(), tall * pitch / CAP, pitch) } }
    val goal by rememberUpdatedState(percent ?: 0)
    val runs = moves && !stopping
    LaunchedEffect(lamp, runs, stopping, percent.takeIf { !runs }) {
        if (!runs) lamp.rest(percent, stopping, moves) else if (percent == null) lamp.wait() else lamp.send { goal }
    }
    Spacer(Modifier.size(with(LocalDensity.current) { (COLUMNS * pitch).toDp() }, with(LocalDensity.current) { (rows * pitch).toDp() }).drawBehind { with(lamp) { draw() } })
}

// --- Orbit: a slanted belt of dots round the figure, with a light at its head. Not known how much: three lights wind round. ---

private val OrbitWidth = 400.dp
private val OrbitHeight = 216.dp
private const val DOTS = 144

/** An ellipse of [rx] x [ry] leaning to the right: far at the top, near at the bottom. Places are by the length of the way, from the top, clockwise. */
internal class Ellipse(private val rx: Float, private val ry: Float) {
    private val x = FloatArray(PARTS + 1)
    private val y = FloatArray(PARTS + 1)
    private val close = FloatArray(PARTS + 1)

    init {
        val way = DoubleArray(PARTS + 1)
        for (i in 1..PARTS) ((i - 0.5) / PARTS * 2 * PI).let { a -> way[i] = way[i - 1] + hypot(rx * cos(a), ry * sin(a)) }
        var i = 0
        for (n in 0..PARTS) {
            val want = way[PARTS] * n / PARTS
            while (i < PARTS - 1 && way[i + 1] <= want) i++
            val a = (i + (want - way[i]) / (way[i + 1] - way[i])) / PARTS * 2 * PI
            val right = rx * sin(a)
            val down = -ry * cos(a)
            x[n] = (right * cos(LEAN) - down * sin(LEAN)).toFloat()
            y[n] = (right * sin(LEAN) + down * cos(LEAN)).toFloat()
            close[n] = (0.5 - cos(a) / 2).toFloat()
        }
    }

    private fun of(values: FloatArray, u: Float): Float {
        val at = (u - floor(u)) * PARTS
        val i = at.toInt().coerceAtMost(PARTS - 1)
        return values[i] + (values[i + 1] - values[i]) * (at - i)
    }

    /** From its middle; [wide]: how many times as large. */
    fun at(u: Float, wide: Float = 1f) = Offset(of(x, u) * wide, of(y, u) * wide)

    /** 0 at the far side, 1 at the near one. */
    fun near(u: Float) = of(close, u)

    private companion object {
        const val PARTS = 720
        const val LEAN = -0.15
    }
}

private val Warm = Color(255, 247, 232)
private val Sand = Color(255, 218, 170)
private val Ice = Color(150, 163, 176)
private val Cold = Color(205, 208, 212)

/** A soft round light, drawn at any size. */
private fun halo(color: Color): ImageBitmap {
    val stops = floatArrayOf(0f, 0.18f, 0.42f, 0.7f, 1f)
    val light = floatArrayOf(1f, 0.5f, 0.17f, 0.045f, 0f)
    val side = 96
    return picture(IntArray(side * side) { p ->
        val far = hypot(p % side + 0.5f - side / 2, p / side + 0.5f - side / 2) / (side / 2)
        val k = (1..4).firstOrNull { far <= stops[it] }?.let { light[it - 1] + (light[it] - light[it - 1]) * (far - stops[it - 1]) / (stops[it] - stops[it - 1]) } ?: 0f
        color.copy(alpha = k).let { (it.alpha * 255).roundToInt() shl 24 or ((it.red * 255).roundToInt() shl 16) or ((it.green * 255).roundToInt() shl 8) or (it.blue * 255).roundToInt() }
    }, side).asImageBitmap()
}

/** The belt and its lights, [dp] px a dp of the drawing. */
private class Belt(private val dp: Float) {
    private val path = Ellipse(158 * dp, 97 * dp)
    private val sand = halo(Sand)
    private val warm = halo(Warm)
    private val dot = 1.95f * dp

    private fun DrawScope.glow(light: ImageBitmap, at: Offset, radius: Float, alpha: Float) {
        if (alpha <= 0.004f) return
        val side = (2 * radius).roundToInt()
        drawImage(light, dstOffset = IntOffset((center.x + at.x - radius).roundToInt(), (center.y + at.y - radius).roundToInt()), dstSize = IntSize(side, side), alpha = min(1f, alpha))
    }

    private fun DrawScope.disc(at: Offset, radius: Float, color: Color, alpha: Float) {
        if (alpha > 0.004f) drawCircle(color, radius, center + at, alpha.coerceAtMost(1f))
    }

    /** One dot of the belt and the weaker one on each side of it. */
    private fun DrawScope.grain(u: Float, wide: Float, apart: Float, i: Int, light: Float, color: Color, alpha: Float, uneven: Boolean) {
        val near = path.near(u)
        for (side in -1..1) {
            val v = if (side == 0 || !uneven) light else light * (0.7f + 0.6f * chance(i, side))
            val radius = dot * (0.7f + 0.42f * near) * (if (side == 0) 1f else 0.62f) * (0.72f + 0.28f * min(1f, v))
            val at = if (side == 0) path.at(u, wide) else path.at(if (uneven) u + 0.5f / DOTS else u, wide * (1 + side * apart * 4.4f * (0.6f + 0.5f * near) / 158 * 1.25f))
            if (side == 0 && v > 0.7f) glow(sand, at, radius * 5, (v - 0.6f) * 0.5f * alpha)
            disc(at, radius, color, v * (if (side == 0) 1f else 0.3f) * (0.68f + 0.32f * near) * alpha)
        }
    }

    private fun DrawScope.lamp(u: Float, wide: Float, radius: Float, cold: Float, alpha: Float) {
        val at = path.at(u, wide)
        val s = radius * (0.72f + 0.5f * path.near(u))
        glow(sand, at, s * 9.5f, 0.55f * alpha * (1 - cold))
        glow(warm, at, s * 2.6f, 0.8f * alpha * (1 - cold))
        disc(at, s, lerp(Warm, Cold, cold), alpha * (1 - 0.1f * cold))
    }

    /** Lit up to [front] with a slow comet that joins its head; [cold]: how far it has gone out. */
    fun DrawScope.sending(front: Float, time: Float, cold: Float, comet: Boolean, alpha: Float) {
        val color = lerp(Warm, Cold, cold)
        val head = time / 5.2f % 1 * (front + 0.12f)
        for (i in 0 until DOTS) {
            val u = i / DOTS.toFloat()
            if (u > front || front == 0f) {
                val near = path.near(u)
                if (i % 2 == 0) disc(path.at(u), dot * (0.4f + 0.36f * near), Ice, (0.3f + 0.3f * near) * alpha)
                continue
            }
            val behind = head - u
            val light = 0.7f + 0.3f * exp((u - front) * 7) + if (comet && behind >= 0) 0.55f * exp(-behind * 20) else 0f
            grain(u, 1f, 1f, i, light + (0.55f - light) * cold, color, alpha, uneven = true)
        }
        lamp(front, 1f, dot * (2.3f - 0.3f * cold), cold, alpha)
    }

    /** Three lights that wind inwards, each with its tail still outside. */
    fun DrawScope.waiting(time: Float, alpha: Float) {
        val tail = (DOTS * ARM).toInt()
        for (arm in 0..2) {
            val head = time / 9 + arm / 3f
            for (i in tail downTo 1) {
                val f = i / tail.toFloat()
                grain(head - f * ARM, 0.88f + 0.34f * f, 1 - 0.6f * f, i, 0.06f + (1 - f).pow(0.9f), Warm, alpha, uneven = false)
            }
            lamp(head, 0.88f, dot * 2.1f, 0f, alpha)
        }
    }

    private companion object {
        const val ARM = 0.37f
    }
}

@Composable
private fun Orbit(fraction: Float?, stopping: Boolean, moves: Boolean, scale: Float) {
    val density = LocalDensity.current
    val resources = LocalResources.current
    val runs = moves && !stopping
    val pulse = rememberPulse(runs, fraction)
    val cold = turned(stopping, moves)
    val waits = turned(fraction == null && !stopping, moves)
    val belt = remember(density, scale) { Belt(density.density * scale) }
    val pitch = with(density) { (4.dp * scale).toPx().roundToInt() }.coerceAtLeast(1)
    val side = with(density) { IntSize((OrbitWidth * scale).roundToPx(), (OrbitHeight * scale).roundToPx()) }
    val shape = Modifier.size(OrbitWidth * scale, OrbitHeight * scale)
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Spacer(shape.drawBehind {
            val time = pulse.time
            with(belt) {
                if (waits.value > 0) waiting(time, waits.value)
                if (waits.value < 1) {
                    if (fraction != null) sending(pulse.front, time, cold.value, comet = runs, alpha = 1 - waits.value) else sending(0f, time, 1f, comet = false, alpha = 1 - waits.value)
                }
            }
        })
        val rows = 18
        DotText(fraction?.let(::percent), pitch, if (stopping) 0.62f else 1f, Offset(side.width / 2f, side.height / 2f + rows * pitch / 2f), moves, shape) {
            val dots = figure(percent(fraction!!), rows) { c, tall -> archivoDots(resources, c.toString(), tall * pitch / CAP, pitch) }
            val middle = ((dots.maxOfOrNull { it.col } ?: 0) + 1) / 2
            dots.map { it.copy(col = it.col - middle) }
        }
    }
}

// --- Cover: a tile of dots that light up from the left, with the figure beside it. ---

internal const val CELLS = 30
private val TilePitch = 3.5.dp
private val Room = Color(0xFF0B0B0D)

/** When each dot of the tile lights, 0..1: from left to right with a ragged edge, and as many as the fraction says. */
internal val Turns: FloatArray by lazy {
    FloatArray(CELLS * CELLS).also { at -> at.indices.sortedBy { it % CELLS + chance(it, 1) * 3.4f }.forEachIndexed { n, i -> at[i] = (n + 0.5f) / at.size } }
}

/** The app's picture: it has none here, so its first letter ([ink]: how much of each dot it covers). */
internal class TileLight(private val ink: FloatArray) {
    val color = FloatArray(CELLS * CELLS * 3)

    private fun channel(i: Int, k: Int): Float {
        val back = Back[k] * (1.15f - 0.4f * (i / CELLS) / CELLS)
        return back + (Letter[k] - back) * ink[i]
    }

    /** [front] of it lit, by [time]; [cold]: how far the light has gone down; [waits]: nothing is lit yet; [moves]: dots are on their way. */
    fun light(front: Float, time: Float, cold: Float, waits: Boolean, moves: Boolean) {
        for (i in Turns.indices) {
            val past = front - Turns[i]
            val hot = if (moves) max(0f, 1 - past / 0.035f) * 0.8f else 0f
            for (k in 0..2) {
                val full = channel(i, k)
                color[i * 3 + k] = if (waits || past < 0) full * (if (waits) 0.3f else 0.24f) + 6 else (full * (1 - 0.48f * cold)).let { it + (Hot[k] - it) * hot }
            }
        }
        if (moves && front < 0.97f) for (i in 0 until FLYING) {
            val life = time * 0.55f + chance(i, 2)
            val lap = floor(life).toInt()
            val far = 1 - (life - lap)
            val y = (chance(i, lap + 3) * CELLS).toInt()
            val edge = front * CELLS
            for (n in 0..2) {
                val x = floor(edge + 1 + far * (CELLS - edge)).toInt() + n
                if (x < CELLS && x > edge) for (k in 0..2) (y * CELLS + x).let { color[it * 3 + k] = max(color[it * 3 + k], Hot[k] * Tail[n] * min(1f, (1 - far) * 4)) }
            }
        }
    }

    private companion object {
        val Back = floatArrayOf(92f, 112f, 134f)
        val Letter = floatArrayOf(250f, 246f, 238f)
        val Hot = floatArrayOf(255f, 240f, 218f)
        val Tail = floatArrayOf(0.85f, 0.4f, 0.16f)
        const val FLYING = 9
    }
}

/** The dots of [letter] in the middle of the tile. */
internal fun tileInk(letter: List<Dot>): FloatArray = FloatArray(CELLS * CELLS).also { ink ->
    if (letter.isEmpty()) return@also
    val left = (CELLS - letter.maxOf { it.col } - 1 - letter.minOf { it.col }) / 2
    val top = (CELLS - letter.maxOf { it.row } - 1 - letter.minOf { it.row }) / 2
    for (d in letter) if (d.col + left in 0 until CELLS && d.row + top in 0 until CELLS) ink[(d.row + top) * CELLS + d.col + left] = d.light
}

private class Tile(private val pitch: Int, ink: FloatArray) {
    private val light = TileLight(ink)
    private val stamps = dotStamps(pitch)
    private val px = IntArray(CELLS * CELLS * pitch * pitch)
    private val soft = IntArray(CELLS * CELLS)
    private val dots = picture(px, CELLS * pitch)
    private val around = picture(soft, CELLS)
    private val images = dots.asImageBitmap() to around.asImageBitmap()

    fun DrawScope.draw(front: Float, time: Float, cold: Float, waits: Boolean, moves: Boolean) {
        light.light(front, time, cold, waits, moves)
        for (i in soft.indices) {
            val c = light.color
            val rgb = c[3 * i].roundToInt() shl 16 or (c[3 * i + 1].roundToInt() shl 8) or c[3 * i + 2].roundToInt()
            soft[i] = 0xFF shl 24 or rgb
            paintDot(px, i, CELLS, pitch, stamps[(maxOf(c[3 * i], c[3 * i + 1], c[3 * i + 2]) / 255 * STEPS).roundToInt()], rgb, 1f)
        }
        dots.setPixels(px, 0, dots.width, 0, 0, dots.width, dots.height)
        around.setPixels(soft, 0, CELLS, 0, 0, CELLS, CELLS)
        drawRect(Room)
        drawImage(images.first, filterQuality = FilterQuality.None)
        drawImage(images.second, dstSize = IntSize(dots.width, dots.height), alpha = 0.3f, blendMode = BlendMode.Plus, filterQuality = FilterQuality.Low)
    }
}

@Composable
private fun Cover(fraction: Float?, stopping: Boolean, moves: Boolean, name: String) {
    val density = LocalDensity.current
    val resources = LocalResources.current
    val runs = moves && !stopping
    val pulse = rememberPulse(runs, fraction)
    val cold = turned(stopping, moves)
    val pitch = with(density) { TilePitch.toPx().roundToInt() }
    val letter = name.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty()
    val tile by produceState<Tile?>(null, letter, pitch) {
        value = withContext(Dispatchers.Default) { Tile(pitch, tileInk(archivoDots(resources, letter, 20 * pitch / CAP, pitch))) }
    }
    val side = with(density) { (CELLS * pitch).toDp() }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(side).clip(RoundedCornerShape(corner(12.dp))).drawBehind { tile?.run { draw(pulse.front, pulse.time, cold.value, fraction == null, runs) } })
        val dot = with(density) { 2.5.dp.toPx().roundToInt() }
        val rows = 16
        DotText(fraction?.let(::percent), dot, if (stopping) 0.62f else 1f, Offset(0f, (rows * dot).toFloat()), moves, Modifier.size(100.dp, with(density) { (rows * dot).toDp() })) {
            figure(percent(fraction!!), rows) { c, tall -> archivoDots(resources, c.toString(), tall * dot / CAP, dot) }
        }
    }
}
