package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.nosferatuzodd7.orbislinktv.R
import kotlin.math.roundToInt

/** What the Orbit backdrop shows. */
enum class OrbitLayer { Video, Still, None }

/**
 * The still stands in for the video whenever the video must not or cannot play: the Still choice, the system's
 * "remove animations", a screen that needs the decoder ([videoAllowed] false: the session and the stream), or a video
 * that failed or stuttered on this TV.
 */
fun orbitLayer(motion: Motion, animationsOn: Boolean, videoAllowed: Boolean, failed: Boolean) = when {
    motion == Motion.Off -> OrbitLayer.None
    motion == Motion.Video && animationsOn && videoAllowed && !failed -> OrbitLayer.Video
    else -> OrbitLayer.Still
}

/**
 * A black veil over the picture: the stronger the chosen intensity, the thinner the veil. On the Consoles billboard
 * ([billboard]) it is thin (0.40–0.55): its text keeps to the left, where the baked scrims protect it, and ContrastTest
 * checks every text there over each palette's brightest frame. Elsewhere it stays at 0.70–0.78, where text keeps 6:1
 * over the brightest pixel of either video even where no scrim reaches (docs/design.md, "Orbit").
 */
fun orbitVeil(intensity: Intensity, billboard: Boolean = false) = when (intensity) {
    Intensity.Low -> if (billboard) 0.55f else 0.78f
    Intensity.Medium -> if (billboard) 0.45f else 0.74f
    Intensity.High -> if (billboard) 0.40f else 0.70f
}

@RawRes
private fun OrbitPalette.video() = when (this) {
    OrbitPalette.Graphite -> R.raw.orbit_graphite
    OrbitPalette.Indigo -> R.raw.orbit_indigo
}

@DrawableRes
private fun OrbitPalette.still() = when (this) {
    OrbitPalette.Graphite -> R.drawable.orbit_graphite_still
    OrbitPalette.Indigo -> R.drawable.orbit_indigo_still
}

/** Both videos and stills are 16:9 (1280×720). */
private const val ORBIT_ASPECT = 16f / 9f

/**
 * The scene composed to the right: the picture fills the screen, then grows by this much from its left edge, so the
 * cluster at its centre sits at about 62% of the width, away from the left-aligned text.
 */
private const val ORBIT_ZOOM = 1.24f

/**
 * Lays the picture out at the cover size times [ORBIT_ZOOM], its left edge where a centred cover crop puts it and
 * centred vertically: the same frame for the still and the video, so the swap does not move anything.
 */
private fun Modifier.composedRight() = layout { measurable, constraints ->
    val sw = constraints.maxWidth
    val sh = constraints.maxHeight
    val coverW = maxOf(sw.toFloat(), sh * ORBIT_ASPECT)
    val coverH = coverW / ORBIT_ASPECT
    val w = (coverW * ORBIT_ZOOM).roundToInt()
    val h = (coverH * ORBIT_ZOOM).roundToInt()
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(sw, sh) { placeable.place(((sw - coverW) / 2).roundToInt(), (sh - h) / 2) }
}

/**
 * The Orbit backdrop: the palette's first frame, and the 16 s loop behind it in a SurfaceView (its own hardware layer:
 * the interface is not drawn again for each video frame). The still is drawn above the video's hole until the first
 * frame is out, so nothing flashes black. The player exists only while the app is started and [videoAllowed]; leaving
 * either releases the decoder, coming back starts a new one. Black shows through where nothing is drawn.
 */
@Composable
fun OrbitBackground(appearance: Appearance, videoAllowed: Boolean, modifier: Modifier = Modifier, billboard: Boolean = false) {
    val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val playing = started.isAtLeast(Lifecycle.State.STARTED)
    // Read again each time the app comes back: the viewer may have changed it in the system's settings meanwhile.
    val animationsOn = remember(playing) { ValueAnimator.areAnimatorsEnabled() }
    var failed by remember(appearance.orbit) { mutableStateOf(false) }
    val layer = orbitLayer(appearance.motion, animationsOn, videoAllowed && playing, failed)
    if (layer == OrbitLayer.None) return
    // Eased between screens; drawn in the UI layer only while it changes, the video goes on in its own plane.
    val veil by animateFloatAsState(orbitVeil(appearance.intensity, billboard), tween(200), label = "veil")
    Box(modifier.fillMaxSize().clipToBounds().drawWithContent { drawContent(); drawRect(Color.Black, alpha = veil) }) {
        var showing by remember(appearance.orbit, layer) { mutableStateOf(false) }
        if (layer == OrbitLayer.Video) key(appearance.orbit) {
            val video = appearance.orbit.video()
            AndroidView(
                factory = { OrbitVideoView(it, video, onFirstFrame = { showing = true }, onFail = { failed = true }) },
                modifier = Modifier.composedRight(),
                onRelease = OrbitVideoView::release,
            )
        }
        if (!showing) Image(painterResource(appearance.orbit.still()), null, Modifier.composedRight(), contentScale = ContentScale.FillBounds)
    }
}

/**
 * A muted MediaPlayer looping one raw video into a SurfaceView behind the window. [onFirstFrame] once a frame is out;
 * an error, no first frame within [START_TIMEOUT_MS], or a decoder that falls behind calls [onFail] once, after the
 * player is released.
 */
@SuppressLint("ViewConstructor") // made only in code, never inflated
private class OrbitVideoView(
    context: Context,
    @RawRes private val video: Int,
    private val onFirstFrame: () -> Unit,
    private val onFail: () -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {
    private var player: MediaPlayer? = null
    private val main = Handler(Looper.getMainLooper())
    private val timeout = Runnable { fail() }

    init {
        isFocusable = false
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val p = MediaPlayer().also { player = it }
        try {
            resources.openRawResourceFd(video).use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            p.setDisplay(holder)
            p.isLooping = true
            p.setVolume(0f, 0f)
            p.setOnInfoListener { _, what, _ ->
                when (what) {
                    MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> { main.removeCallbacks(timeout); onFirstFrame() }
                    MediaPlayer.MEDIA_INFO_VIDEO_TRACK_LAGGING -> fail()
                }
                false
            }
            p.setOnErrorListener { _, _, _ -> fail(); true }
            p.setOnPreparedListener { it.start() }
            main.postDelayed(timeout, START_TIMEOUT_MS)
            p.prepareAsync()
        } catch (e: Exception) {
            fail()
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) = release()

    private fun fail() {
        if (player == null) return
        release()
        onFail()
    }

    fun release() {
        main.removeCallbacks(timeout)
        player?.release()
        player = null
    }

    private companion object {
        const val START_TIMEOUT_MS = 2_500L
    }
}
