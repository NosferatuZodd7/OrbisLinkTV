package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.nosferatuzodd7.orbislinktv.R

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
 * A night veil over the picture: the stronger the chosen intensity, the thinner the veil. Never under 0.70, where
 * text keeps 6:1 and the Orbit muted tone 4.5:1 over the brightest pixel of either video (docs/design.md, "Orbit").
 */
fun orbitVeil(intensity: Intensity) = when (intensity) {
    Intensity.Low -> 0.78f
    Intensity.Medium -> 0.74f
    Intensity.High -> 0.70f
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

/**
 * The Orbit backdrop: the palette's first frame, and over it the 16 s loop once its first frame is drawn. The player
 * exists only while the app is started and [videoAllowed]; leaving either releases the decoder, coming back starts a
 * new one. Night shows through where nothing is drawn.
 */
@Composable
fun OrbitBackground(appearance: Appearance, videoAllowed: Boolean, modifier: Modifier = Modifier) {
    val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val playing = started.isAtLeast(Lifecycle.State.STARTED)
    // Read again each time the app comes back: the viewer may have changed it in the system's settings meanwhile.
    val animationsOn = remember(playing) { ValueAnimator.areAnimatorsEnabled() }
    var failed by remember(appearance.orbit) { mutableStateOf(false) }
    val layer = orbitLayer(appearance.motion, animationsOn, videoAllowed && playing, failed)
    if (layer == OrbitLayer.None) return
    val veil = OrbisTheme.colors.background.copy(alpha = orbitVeil(appearance.intensity))
    Box(modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(veil) }) {
        Image(painterResource(appearance.orbit.still()), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (layer == OrbitLayer.Video) key(appearance.orbit) {
            val video = appearance.orbit.video()
            AndroidView(
                factory = { OrbitVideoView(it, video) { failed = true } },
                modifier = Modifier.fillMaxSize(),
                onRelease = OrbitVideoView::release,
            )
        }
    }
}

/**
 * A muted MediaPlayer looping one raw video into a TextureView, cropped to fill the view. Invisible until the first
 * frame is drawn; an error, no first frame within [START_TIMEOUT_MS], or a decoder that falls behind calls [onFail]
 * once, after the player is released.
 */
@SuppressLint("ViewConstructor") // made only in code, never inflated
private class OrbitVideoView(context: Context, @RawRes private val video: Int, private val onFail: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var videoWidth = 0
    private var videoHeight = 0
    private val main = Handler(Looper.getMainLooper())
    private val timeout = Runnable { fail() }

    init {
        alpha = 0f
        isFocusable = false
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val s = Surface(texture).also { surface = it }
        val p = MediaPlayer().also { player = it }
        try {
            resources.openRawResourceFd(video).use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            p.setSurface(s)
            p.isLooping = true
            p.setVolume(0f, 0f)
            p.setOnVideoSizeChangedListener { _, w, h -> videoWidth = w; videoHeight = h; crop() }
            p.setOnInfoListener { _, what, _ ->
                when (what) {
                    MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> { main.removeCallbacks(timeout); alpha = 1f }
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

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = crop()

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    /** Fills the view and cuts what overflows, like ContentScale.Crop, on a screen that is not 16:9. */
    private fun crop() {
        if (videoWidth == 0 || videoHeight == 0 || width == 0 || height == 0) return
        val scale = maxOf(width.toFloat() / videoWidth, height.toFloat() / videoHeight)
        setTransform(Matrix().apply { setScale(videoWidth * scale / width, videoHeight * scale / height, width / 2f, height / 2f) })
    }

    private fun fail() {
        if (player == null) return
        release()
        onFail()
    }

    fun release() {
        main.removeCallbacks(timeout)
        player?.release()
        player = null
        surface?.release()
        surface = null
        alpha = 0f
    }

    private companion object {
        const val START_TIMEOUT_MS = 2_500L
    }
}
