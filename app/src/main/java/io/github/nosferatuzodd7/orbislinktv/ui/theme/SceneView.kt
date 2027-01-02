// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.animation.ValueAnimator
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.scene.AsciiScene
import io.github.nosferatuzodd7.orbislinktv.remoteplay.scene.SceneCeiling
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The most letters a scene has on a TV, across and down (docs/design.md, "Themes"). */
private const val MOST_COLUMNS = 96
private const val MOST_ROWS = 54

/** How fast this TV draws each scene: known for as long as the app runs, so a slow one does not try again on every page. */
private val ceilings = HashMap<String, SceneCeiling>()

/**
 * The [theme]'s scene, in the bottom right corner of this place: a drawing, with nothing to read, hear or press. Each picture is
 * made on a thread of its own, the next only after the last is shown, and none while it is [covered], scrolled out of the
 * window or behind another app; with the system's animations off, or on a TV too slow for it, it is one still picture.
 * Nothing at all where its library does not load.
 */
@Composable
internal fun SceneView(theme: Theme, covered: Boolean, modifier: Modifier = Modifier) {
    val name = theme.scene ?: return
    val resources = LocalResources.current
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val still = remember(inFront) { !ValueAnimator.areAnimatorsEnabled() }
    var place by remember { mutableStateOf(IntSize.Zero) }
    var inView by remember { mutableStateOf(true) }
    var above by remember { mutableFloatStateOf(0f) } // how much of it has gone past the page's top edge
    var shown by remember(name) { mutableStateOf<ImageBitmap?>(null) }
    val resting by rememberUpdatedState(covered || !inFront || !inView)
    LaunchedEffect(name, place, still) {
        if (place == IntSize.Zero) return@LaunchedEffect
        val thread = Executors.newSingleThreadExecutor { Thread(it, "scene") }.asCoroutineDispatcher()
        var stage: Stage? = null
        try {
            withContext(thread) { stage = Stage.make(resources, name, place) }
            val on = stage ?: return@LaunchedEffect
            val ceiling = ceilings.getOrPut(name) { SceneCeiling(theme.pictures) }
            var seconds = on.scene.stillSecond // it starts as it looks best, and moves on from there
            while (!still && ceiling.perSecond > 0) {
                val began = SystemClock.uptimeMillis()
                shown = withContext(thread) { on.picture(seconds) }
                ceiling.drew(on.took)
                delay((1000L / ceiling.perSecond.coerceAtLeast(1) - (SystemClock.uptimeMillis() - began)).coerceAtLeast(1))
                seconds += ((SystemClock.uptimeMillis() - began) / 1000.0).coerceAtMost(0.1)
                snapshotFlow { resting }.first { !it }
            }
            shown = withContext(thread) { on.picture(on.scene.stillSecond) }
        } finally {
            withContext(NonCancellable + thread) { stage?.scene?.close() }
            thread.close()
        }
    }
    // Late and softly: by then a last screen on its way has come, and this is gone.
    val drawn by remember(name) { derivedStateOf { shown != null } } // a new picture draws this again, and composes nothing
    val light by animateFloatAsState(if (drawn) 1f else 0f, tween(400, delayMillis = 200), label = "scene")
    val background = OrbisTheme.colors.background
    Spacer(
        modifier
            .testTag(SCENE_TAG)
            .onSizeChanged { place = it }
            .onGloballyPositioned { val seen = it.boundsInRoot(); inView = !seen.isEmpty; above = seen.top - it.positionInRoot().y }
            .drawBehind {
                val picture = shown ?: return@drawBehind
                drawImage(picture, Offset(size.width - picture.width, size.height - picture.height), alpha = light)
                // Cut by that edge it ends softly: there is nothing behind it there but the background's one colour.
                if (above > 0f) drawRect(Brush.verticalGradient(listOf(background, Color.Transparent), above, above + 24.dp.toPx()), Offset(0f, above), Size(size.width, 24.dp.toPx()))
            },
    )
}

internal const val SCENE_TAG = "scene"

/** A scene and its two pictures: one is shown while the other is made. */
private class Stage(val scene: AsciiScene) {
    private val pixels = ByteBuffer.allocateDirect(scene.width * scene.height * 4)
    private val bitmaps = List(2) { createBitmap(scene.width, scene.height) }
    private val pictures = bitmaps.map { it.asImageBitmap() }
    private var next = 0

    /** What the last picture took, in ms. */
    var took = 0f
        private set

    fun picture(seconds: Double): ImageBitmap {
        val began = System.nanoTime()
        scene.draw(seconds, pixels)
        next = 1 - next
        pixels.rewind()
        bitmaps[next].copyPixelsFromBuffer(pixels)
        took = (System.nanoTime() - began) / 1e6f
        return pictures[next]
    }

    companion object {
        /** As many letters as fit in [place], up to the TV's ceiling: fewer, never smaller than they can be told apart. */
        fun make(resources: Resources, name: String, place: IntSize): Stage? {
            val tall = maxOf(ceil(place.height / MOST_ROWS.toFloat()).toInt(), 8)
            val wide = (tall * 0.6f / LINE).roundToInt()
            val (columns, rows) = minOf(place.width / wide, MOST_COLUMNS) to minOf(place.height / tall, MOST_ROWS)
            if (columns < 1 || rows < 1) return null
            return AsciiScene.make(name, columns, rows, sceneLetters(resources, wide, tall), wide, tall)?.let(::Stage)
        }
    }
}

/** A line of letters, as a share of the type's size: as close as OrbisLink sets them. */
private const val LINE = 1.12f

/** ' ' to '~' in JetBrains Mono, one under the other, each [wide] x [tall] px and one byte of ink a pixel. */
internal fun sceneLetters(resources: Resources, wide: Int, tall: Int): ByteArray {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = resources.getFont(R.font.jetbrains_mono_regular)
        textSize = tall / LINE
        color = android.graphics.Color.WHITE
    }
    val sheet = createBitmap(wide, tall * 95)
    val canvas = Canvas(sheet)
    val baseline = (tall - paint.ascent() - paint.descent()) / 2
    for (i in 1 until 95) {
        canvas.save()
        canvas.clipRect(0, i * tall, wide, (i + 1) * tall)
        canvas.drawText((' ' + i).toString(), 0f, i * tall + baseline, paint)
        canvas.restore()
    }
    val ink = IntArray(wide * tall * 95).also { sheet.getPixels(it, 0, wide, 0, 0, wide, tall * 95); sheet.recycle() }
    return ByteArray(ink.size) { (ink[it] ushr 24).toByte() }
}
