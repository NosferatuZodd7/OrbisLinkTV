// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionCoordinator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.tileArt
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.tileAtlas
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusEasing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A launch the user started from the billboard: the console, its tile's bounds in the window and its picture. */
internal data class Launch(val console: Console, val from: Rect?, val art: ImageBitmap?, val cancelled: Boolean = false)

/**
 * The launch's one motion, over the whole window (the top bar too). At Streaming the console's tile grows into the
 * screen (its bounds to the window's, 12 dp corners to none, 400 ms) over a scrim to 60% black; then [onExpanded] opens
 * the stream under it, and it fades out (200 ms) once the first frame is shown, 2 s at most. Back while it grows
 * ([Launch.cancelled]) or a session that ends meanwhile fades it out from where it is, and nothing opens. Coming back
 * from [streamRoute], black fades out in 250 ms. With the system's animations off every step is a cut. [onDone] ends
 * the launch. It takes no focus and no keys: the stream is live under the fading cover.
 */
@Composable
internal fun LaunchLayer(flight: Launch?, coordinator: SessionCoordinator, route: String?, streamRoute: String, onExpanded: () -> Unit, onDone: () -> Unit) {
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    val grow = remember { Animatable(0f) }
    val shown = remember { Animatable(1f) }
    var cover by remember { mutableStateOf<Launch?>(null) }
    suspend fun fadeOut(ms: Int) {
        if (motion) shown.animateTo(0f, tween(ms, easing = LinearEasing)) else shown.snapTo(0f)
        cover = null
    }
    LaunchedEffect(flight) {
        val current = flight ?: return@LaunchedEffect
        val state = coordinator.state
        if (current.cancelled) {
            if (cover != null) fadeOut(200)
            state.first { it.isOver }
            return@LaunchedEffect onDone()
        }
        if (state.first { it.isOver || it is SessionState.Streaming }.isOver) return@LaunchedEffect onDone()
        grow.snapTo(if (motion) 0f else 1f)
        shown.snapTo(1f)
        cover = current
        coroutineScope {
            val growing = launch { if (motion) grow.animateTo(1f, tween(400, easing = FocusEasing)) }
            val ending = launch { state.first { it.isOver }; growing.cancel() }
            growing.join()
            ending.cancel()
        }
        if (state.value.isOver) { // a quit right after connecting: back over the billboard, no stream
            fadeOut(200)
            return@LaunchedEffect onDone()
        }
        onExpanded()
        // The surface attaches under the cover now; the codec starts at the next keyframe.
        withTimeoutOrNull(2_000) { while (coordinator.framesShown() <= 0 && !state.value.isOver) delay(50) }
        fadeOut(200)
        onDone()
    }

    val launched = cover
    if (launched != null) {
        val atlas = tileAtlas()
        val scrim = ImageBitmap.imageResource(R.drawable.scrim_bottom)
        val amber = OrbisTheme.colors.warn
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.6f * grow.value * shown.value) })
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = grow.value
                    // No tile composed (the row scrolled far): a centred 16:9 card, 40% of the window wide.
                    val from = launched.from?.takeIf { it.width > 0f && it.height > 0f }
                        ?: Rect(size.width * 0.3f, (size.height - size.width * 0.4f * 9f / 16f) / 2, size.width * 0.7f, (size.height + size.width * 0.4f * 9f / 16f) / 2)
                    scaleX = lerp(from.width / size.width, 1f, t)
                    scaleY = lerp(from.height / size.height, 1f, t)
                    translationX = lerp(from.left, 0f, t)
                    translationY = lerp(from.top, 0f, t)
                    transformOrigin = TransformOrigin(0f, 0f)
                    alpha = shown.value
                    // The radius in the layer's own space, so it reads 12 dp at the tile's size.
                    shape = RoundedCornerShape(lerp(12.dp.toPx(), 0f, t) / scaleX)
                    clip = true
                }
                .tileArt(atlas, scrim, launched.art, launched.console.id, launched.console.state, amber),
        )
    }

    // Back from the stream: the picture folds back into the billboard through black.
    var black by remember { mutableFloatStateOf(0f) }
    val previous = remember { arrayOfNulls<String>(1) }
    val returning = motion && previous[0] == streamRoute && route != streamRoute
    SideEffect {
        if (returning) black = 1f // before this frame is drawn, so the billboard never flashes first
        previous[0] = route
    }
    LaunchedEffect(route) { if (returning) animate(1f, 0f, animationSpec = tween(250, easing = LinearEasing)) { value, _ -> black = value } }
    Box(Modifier.fillMaxSize().drawBehind { if (black > 0f) drawRect(Color.Black, alpha = black) })
}
