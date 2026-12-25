// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.animation.ValueAnimator
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.nosferatuzodd7.orbislinktv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Letters made of dots of light (docs/design.md, "Billboard"): white dots with a little warm light around them. A text's dots
// are found once and kept, a still picture is two small bitmaps, and only what changes is painted again.

/** One dot of a text: its column from the text's left edge, its row from the baseline (-1 is the first above it) and its light, 0..1. */
internal data class Dot(val col: Int, val row: Int, val light: Float)

// Archivo's capitals and small letters, as a share of the type's size (its OS/2 table).
internal const val CAP = 0.686f
private const val SMALL = 0.526f

/** Fewer rows of dots than this in a capital, and a name is a sign to decipher. */
private const val MIN_ROWS = 14

/** A dot's side in whole px for type of [size] px (5 at 112 px, never under 3), or null where a capital would have too few of them to read well. */
internal fun dotPitch(size: Float): Int? = max(3, (size * 5 / 112).roundToInt()).takeIf { (size * CAP / it).roundToInt() >= MIN_ROWS }

// Latin, with the accents of its languages, and the punctuation people type. Whatever else Archivo has not, the system draws.
private val Latin = Regex("[ -~\\u00A0-\\u017F\\u0218-\\u021B\\u1EA0-\\u1EF9\\u2013-\\u2015\\u2018-\\u201A\\u201C-\\u201E\\u2022\\u2026]+")

/** Whether Archivo has every letter of [text]. */
internal fun inArchivo(text: String) = Latin.matches(text)

/** What [letters] asks of a font at one size. */
internal interface Pen {
    fun width(text: String): Float

    /** The ink (0..255) of [letter] in a picture of [width] x [height], [zoom] times its size, from [x]: each band between its rows, with its own baseline and height. */
    fun ink(letter: String, width: Int, height: Int, zoom: Float, x: Float, bands: List<Band>): IntArray
}

internal class Band(val top: Int, val bottom: Int, val baseline: Float, val tall: Float)

/** Archivo, at [size] px. */
private class ArchivoPen(resources: Resources, private val size: Float) : Pen {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = resources.getFont(R.font.archivo_semicondensed_extrabold)
        letterSpacing = -0.005f
        textSize = size
    }

    override fun width(text: String) = paint.measureText(text)

    override fun ink(letter: String, width: Int, height: Int, zoom: Float, x: Float, bands: List<Band>): IntArray {
        val picture = createBitmap(width, height)
        val canvas = Canvas(picture)
        for (band in bands) canvas.withSave {
            clipRect(0, band.top, width, band.bottom)
            translate(x, band.baseline)
            scale(zoom, zoom * band.tall)
            drawText(letter, 0f, 0f, paint)
        }
        return IntArray(width * height).also { picture.getPixels(it, 0, width, 0, 0, width, height); picture.recycle() }.apply { for (i in indices) this[i] = this[i] ushr 24 }
    }
}

/** How many px of a letter's large picture make one dot, each way. */
private const val FINE = 8

/**
 * The dots of one line. Each letter is drawn large, its height brought to whole dots (capitals and small letters each to
 * their own) and its place moved by half a dot at most, to where its stems are sharpest, with a dark dot kept from the
 * letter before. Then one light for each dot.
 */
internal fun letters(text: String, size: Float, pitch: Int, pen: Pen): List<Dot> {
    val cap = size * CAP / pitch
    val small = size * SMALL / pitch
    val up = ceil(cap * 1.4f).toInt() // rows above the baseline
    val rows = up + ceil(cap * 0.5f).toInt()
    val ends = IntArray(rows + 2) { NONE } // the last dot of each row so far, from the row above the first
    var gap = 2
    val dots = ArrayList<Dot>()
    text.forEachIndexed { i, char ->
        val letter = char.toString()
        val wide = pen.width(letter) / pitch
        if (char == ' ') {
            ends.fill(ends.max())
            gap = 1 + max(3, (wide * 0.75f).roundToInt())
            return@forEachIndexed
        }
        val natural = pen.width(text.substring(0, i + 1)) / pitch - wide
        val left = floor(natural).toInt()
        val cols = ceil(wide).toInt() + 4
        val low = char.isLowerCase()
        val line = if (low) small else cap
        val whole = line.roundToInt()
        // Under the line of the letter's own height by one measure, over it by another.
        val over = if (low) (cap.roundToInt() - whole) / (cap - small) else 1f
        val bands = listOf(
            Band((up - whole) * FINE, rows * FINE, up * FINE.toFloat(), whole / line),
            Band(0, (up - whole) * FINE, (up - whole + line * over) * FINE, over),
        )
        val width = (cols + 1) * FINE
        // Half a dot to the left; each try is then one fine px further to the right.
        val ink = pen.ink(letter, width, rows * FINE, FINE / pitch.toFloat(), (1.5f + natural - left) * FINE, bands)
        val columns = IntArray(width * rows) // the ink of each fine column within a row of dots
        for (p in ink.indices) columns[p / width / FINE * width + p % width] += ink[p]
        var best = FloatArray(0)
        var bestSharp = Float.NEGATIVE_INFINITY
        var bestLeft = 0
        for (move in 0..FINE) {
            val cells = FloatArray(cols * rows)
            var sharp = 0f
            var push = 0
            var near = NONE // the smallest step from the letter before: 2 is one dark dot
            for (c in cells.indices) {
                val from = c % cols * FINE - move
                var sum = 0
                for (x in max(0, from) until from + FINE) sum += columns[c / cols * width + x]
                val v = sum / (255f * FINE * FINE)
                cells[c] = v
                sharp += (v - 0.5f) * (v - 0.5f)
                if (v > 0.3f) for (r in c / cols..c / cols + 2) if (ends[r] != NONE) {
                    val step = left - 2 + c % cols - ends[r]
                    push = max(push, gap - step)
                    near = if (near == NONE) step else min(near, step)
                }
            }
            sharp -= abs(move / FINE.toFloat() - 0.5f) * 2 + if (gap == 2 && near != NONE) 6f * max(0, near - 2) else 0f
            if (sharp > bestSharp) {
                best = cells
                bestSharp = sharp
                bestLeft = left - 2 + push
            }
        }
        gap = 2
        best.forEachIndexed { c, v ->
            val light = ((v - 0.5f) * 1.7f + 0.5f).coerceIn(0f, 1f)
            if (light < 0.2f) return@forEachIndexed
            val col = bestLeft + c % cols
            val row = c / cols
            dots += Dot(col, row - up, light)
            if (light > 0.3f) ends[row + 1] = max(col, ends[row + 1])
        }
    }
    return dots
}

private const val NONE = Int.MIN_VALUE

private val known = LruCache<String, List<Dot>>(32)

/** [letters] in Archivo, found once for each text and size. Slow the first time: never on a frame. */
internal fun archivoDots(resources: Resources, text: String, size: Float, pitch: Int): List<Dot> {
    val key = "$size/$pitch/$text"
    return known[key] ?: letters(text, size, pitch, ArchivoPen(resources, size)).also { known.put(key, it) }
}

/** One light through a text, from its left, in seconds. */
internal const val PASS = 1.9f

/** The dots of a change are at rest after this many seconds; nearly all of it is over in 0.45. */
internal const val CHANGE = 1.2f

/**
 * One text giving way to another: only the dots that differ change, from the top and a little by chance. A dot that is
 * written is too bright at first, then warm, then white; one that goes out is warm and short.
 */
internal class DotChange(was: List<Dot>, text: List<Dot>, strength: Float) {
    val left = min(was.minOfOrNull { it.col } ?: 0, text.minOfOrNull { it.col } ?: 0)
    val top = min(was.minOfOrNull { it.row } ?: 0, text.minOfOrNull { it.row } ?: 0)
    val cols = max(was.maxOfOrNull { it.col } ?: 0, text.maxOfOrNull { it.col } ?: 0) - left + 1
    val rows = max(was.maxOfOrNull { it.row } ?: 0, text.maxOfOrNull { it.row } ?: 0) - top + 1
    private val wide = (text.maxOfOrNull { it.col } ?: 0) - left
    private val full = grid(text) // the text at its brightest
    val from = grid(was)
    val to = FloatArray(full.size) { full[it] * strength }
    private val after = FloatArray(full.size) { i -> 0.34f * (i / cols) / rows + 0.1f * (sin(i * 127.1) * 43758.5453).let { it - floor(it) }.toFloat() }

    /** What each dot shows, over 1 at its hottest, and how warm it is. */
    val now = from.copyOf()
    val heat = FloatArray(full.size)

    private fun grid(dots: List<Dot>) = FloatArray(cols * rows).also { for (d in dots) { val i = (d.row - top) * cols + d.col - left; it[i] = max(it[i], d.light) } }

    /** The dots as they are now, for the change that comes next. */
    fun lit(): List<Dot> = now.indices.filter { now[it] > 0.04f }.map { Dot(it % cols + left, it / cols + top, min(1f, now[it])) }

    /** [t] seconds after the change began; [ray]: when the light that crosses the text left its left edge, or NaN. */
    fun light(t: Float, ray: Float = Float.NaN) {
        val front = if (ray.isNaN()) 0f else (t - ray) / PASS * (wide + 40) - 6
        for (i in now.indices) {
            val a = from[i]
            val b = to[i]
            if (a == 0f && b == 0f) continue
            val age = t - after[i]
            heat[i] = 0f
            now[i] = if (age <= 0f) a else if (b > a) {
                val hot = bell(age / 0.07f) * (b - a)
                heat[i] = (0.7f * exp(-age / 0.14f) * (b - a) - 0.3f * hot).coerceAtLeast(0f)
                b * (1 + 0.4f * hot)
            } else {
                val rest = (a - b) * exp(-age / 0.06f)
                if (rest > 0f) heat[i] = rest / (b + rest)
                b + rest
            }
            if (ray.isNaN() || full[i] == 0f) continue
            val past = front - i % cols
            val hot = bell(past / 2.6f)
            val k = if (past > 0f) exp(-past / 9f) else hot
            now[i] += (full[i] * (1 + 0.4f * hot) - now[i]) * k
            heat[i] = (0.7f * k - 0.3f * hot).coerceAtLeast(0f)
        }
    }

    fun settle() {
        to.copyInto(now)
        heat.fill(0f)
    }

    /** The dots as they are now, [pitch] px each, into [px]: (cols * pitch) x (rows * pitch) colours. */
    fun paint(px: IntArray, pitch: Int, stamps: Array<IntArray>) {
        for (i in now.indices) if (from[i] != 0f || to[i] != 0f) paintDot(px, i, cols, pitch, stamps, now[i], heat[i])
    }
}

/** Dot [i] of a picture [cols] dots wide, in its [pitch] x [pitch] px of [px]: its light, over 1 at its hottest, and how warm it is. */
internal fun paintDot(px: IntArray, i: Int, cols: Int, pitch: Int, stamps: Array<IntArray>, light: Float, heat: Float) {
    val v = min(1f, light)
    val hot = ((light - 0.85f) * 2.5f).coerceIn(0f, 1f)
    val rgb = tone(244, 255, heat, hot) shl 16 or (tone(243, 190, heat, hot) shl 8) or tone(240, 112, heat, hot)
    paintDot(px, i, cols, pitch, stamps[(v * STEPS).roundToInt()], rgb, if (v > 0.04f) v else 0f)
}

/** The same with its shape, its colour and how much of it shows. */
internal fun paintDot(px: IntArray, i: Int, cols: Int, pitch: Int, stamp: IntArray, rgb: Int, alpha: Float) {
    val corner = (i / cols * cols * pitch + i % cols) * pitch
    for (p in stamp.indices) px[corner + p / pitch * cols * pitch + p % pitch] = (stamp[p] * alpha).roundToInt() shl 24 or rgb
}

internal fun bell(x: Float) = exp(-x * x)

/** From white to warm by [heat], then to pure white by [hot]. */
private fun tone(white: Int, warm: Int, heat: Float, hot: Float): Int = (white + (warm - white) * heat).let { it + (255 - it) * hot }.roundToInt()

internal const val STEPS = 32

/** The shape (0..255) of a dot on its [pitch] x [pitch] px, for each of [STEPS] lights: the brighter, the larger. */
internal fun dotStamps(pitch: Int) = Array(STEPS + 1) { step ->
    // Of 3 or 4 px a dot is mostly edge, which gives little light: a little larger, for the weakest name to read (ContrastTest).
    val radius = pitch * ((if (pitch < 5) 0.32f else 0.27f) + 0.16f * step / STEPS)
    IntArray(pitch * pitch) { p ->
        val inside = (0 until 64).count { s ->
            val x = p % pitch + (s % 8 + 0.5f) / 8 - pitch / 2f
            val y = p / pitch + (s / 8 + 0.5f) / 8 - pitch / 2f
            x * x + y * y <= radius * radius
        }
        inside * 255 / 64
    }
}

/** Dots left free around a text, for the light that falls there. */
internal const val EDGE = 15

private val Soft = floatArrayOf(2f, 6.4f).map { wide ->
    val half = ceil(wide * 2.4f).toInt()
    val bell = FloatArray(2 * half + 1) { val x = (it - half) / wide; exp(-x * x / 2) }
    val sum = bell.sum()
    FloatArray(bell.size) { bell[it] / sum }
}

/** The light around the dots, one colour for each dot, [EDGE] dots larger on each side: soft at 2 dots and, wider, at 6.4. */
internal fun glow(light: FloatArray, cols: Int, rows: Int): IntArray {
    val w = cols + 2 * EDGE
    val h = rows + 2 * EDGE
    val all = FloatArray(w * h)
    for (bell in Soft) {
        val half = bell.size / 2
        val side = FloatArray(w * h)
        for (i in light.indices) if (light[i] > 0.25f) {
            val c = i % cols + EDGE
            for (n in max(-half, -c)..min(half, w - 1 - c)) side[(i / cols + EDGE) * w + c + n] += (light[i] - 0.25f) * bell[n + half]
        }
        for (i in side.indices) if (side[i] > 0f) for (n in max(-half, -(i / w))..min(half, h - 1 - i / w)) all[i + n * w] += side[i] * bell[n + half]
    }
    return IntArray(w * h) { (255 * 0.24f * all[it]).roundToInt() shl 24 or 0xFAD6AA }
}

internal fun picture(px: IntArray, width: Int): Bitmap = createBitmap(width, px.size / width).also { it.setPixels(px, 0, width, 0, 0, width, it.height) }

/** A change and its pictures. [place]: where the text's left edge and its last baseline are. */
private class Lit(val change: DotChange, val pitch: Int, val place: State<Offset>) {
    private val stamps = dotStamps(pitch)
    private val px = IntArray(change.cols * change.rows * pitch * pitch)
    private val bitmap = picture(px, change.cols * pitch)
    val dots = bitmap.asImageBitmap()
    val before = around(change.from)
    val after = around(change.to)

    private fun around(light: FloatArray): ImageBitmap = picture(glow(light, change.cols, change.rows), change.cols + 2 * EDGE).asImageBitmap()

    fun paint() {
        change.paint(px, pitch, stamps)
        bitmap.setPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }
}

/** What a text in dots shows and how it moves. While [moving] is false nothing is painted, and nothing asks for a frame. */
internal class DotLamp {
    private var lit by mutableStateOf<Lit?>(null)
    private var time by mutableFloatStateOf(0f) // since the change began
    private var end = 0f
    private var ray = Float.NaN
    private var last = 0L
    var moving by mutableStateOf(false)
        private set

    /** The dots shown, once the text has been found. */
    val shown get() = lit?.change

    /** What a place is measured in: the layout the dots are drawn behind ([litBy]). */
    var room: LayoutCoordinates? = null

    /** The dots of [text] in place of what is shown; the first text is there at once. [text] is not called on the main thread. */
    suspend fun write(pitch: Int, strength: Float, place: State<Offset>, text: () -> List<Dot>) {
        snapshotFlow { place.value }.first { it.isSpecified }
        val old = lit
        val was = if (old?.pitch == pitch) old.change.lit() else emptyList()
        val next = withContext(Dispatchers.Default) {
            val change = DotChange(was, text(), strength)
            if (old == null) change.settle()
            Lit(change, pitch, place).also { it.paint() }
        }
        ray -= time
        end = if (ray.isNaN()) CHANGE else max(CHANGE, ray + PASS)
        time = if (old == null) end else 0f
        lit = next
        moving = old != null
    }

    fun clear() {
        lit = null
        ray = Float.NaN
        last = 0L
        moving = false
    }

    /** One light through the text. */
    fun pass() {
        if (lit == null) return
        ray = time
        end = max(end, time + PASS)
        moving = true
    }

    fun step(nanos: Long) {
        time += if (last == 0L) 1 / 60f else min(0.1f, (nanos - last) / 1e9f)
        last = nanos
        if (time >= end) settle() else lit?.run { change.light(time, ray); paint() }
    }

    fun settle() {
        lit?.run { change.settle(); paint() }
        ray = Float.NaN
        last = 0L
        time = end
        moving = false
    }

    fun DrawScope.draw() {
        val shown = lit ?: return
        val pitch = shown.pitch
        val corner = IntOffset(shown.place.value.x.roundToInt() + shown.change.left * pitch, shown.place.value.y.roundToInt() + shown.change.top * pitch)
        // Of the light around, the old gives its place to the new: too soft to follow each dot.
        val new = if (moving) (time / 0.45f).coerceAtMost(1f) else 1f
        if (new < 1f) drawAround(shown.before, corner, pitch, 1 - new)
        drawAround(shown.after, corner, pitch, new)
        drawImage(shown.dots, dstOffset = corner, filterQuality = FilterQuality.None)
    }

    private fun DrawScope.drawAround(glow: ImageBitmap, corner: IntOffset, pitch: Int, alpha: Float) =
        drawImage(glow, dstOffset = corner - IntOffset(EDGE * pitch, EDGE * pitch), dstSize = IntSize(glow.width * pitch, glow.height * pitch), alpha = alpha, filterQuality = FilterQuality.Low)
}

/** Whether light moves: only on a page in front and not [covered], with the system's animations and the app's motion on. */
@Composable
internal fun lightMoves(covered: Boolean): Boolean {
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    return inFront && !covered && remember(inFront) { ValueAnimator.areAnimatorsEnabled() } && OrbisTheme.appearance.motion != Motion.Off
}

/** A lamp that moves only where light does ([lightMoves]); else each change is there at once. */
@Composable
internal fun rememberDotLamp(covered: Boolean): DotLamp {
    val lamp = remember { DotLamp() }
    val moves = lightMoves(covered)
    LaunchedEffect(lamp.moving, moves) {
        if (lamp.moving && !moves) lamp.settle()
        while (lamp.moving) withFrameNanos(lamp::step)
    }
    return lamp
}

/** The light of [lamp], behind this and past its edges: words it reaches are not dulled. */
internal fun Modifier.litBy(lamp: DotLamp) = onPlaced { lamp.room = it }.drawBehind { with(lamp) { draw() } }

/** The lamp that shows a text, for tests. */
internal val LitBy = SemanticsPropertyKey<DotLamp>("LitBy")
