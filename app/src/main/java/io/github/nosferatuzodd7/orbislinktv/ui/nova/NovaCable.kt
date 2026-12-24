// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.nova

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// What moves on the cable, and when: no drawing here. A light goes from who speaks to who listens. Only a question and a
// sending repeat; a reading's wave belongs to its answer; everything else happens once and then stands still.

/** What the cable says; [state] has its shape and its colour. */
internal enum class Cable(val state: NovaPanelState) {
    On(NovaPanelState.Connected),

    /** A newer NOVA leaves from this TV when the person wants: a white bead waits by the TV. */
    Newer(NovaPanelState.Connected),

    /** Delivered, and waits for the console's restart: an amber bead by the console. */
    Waits(NovaPanelState.Connected),
    Asks(NovaPanelState.Working),
    Sends(NovaPanelState.Working),
    Off(NovaPanelState.NotConnected),
    Silent(NovaPanelState.NoAnswer),
    Failed(NovaPanelState.Failed),
}

/** The pictures that move. */
internal enum class Glint { Reading, Question, Unheard, Broken, Sending, Offer, Held }

/** A place on the cable: a [share] of it from the console's end, and [dp] more. */
internal data class Place(val share: Float, val dp: Float = 0f)

/** Where a bead waits, away from the circle of its end. */
private const val BEAD = 46f
private val AtConsole = Place(0f)
private val AtTv = Place(1f)
private val ByConsole = Place(0f, BEAD)
private val ByTv = Place(1f, -BEAD)

/** Where what does not get through ends: a little after the cable's break. */
private val AtBreak = Place(CUT + 0.07f)

internal val Travel = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
internal val Land = CubicBezierEasing(0f, 0f, 0.2f, 1f)

/** [glint] goes [from] one place [to] another, [at] ms into its passage and for [lasts]; [comes] and [goes] are the shares of that time in which it appears and goes away. */
internal class Light(
    val glint: Glint, val from: Place, val to: Place = from, val at: Int = 0, val lasts: Int = 0, val ease: Easing = LinearEasing,
    val most: Float = 1f, val comes: Float = 0f, val goes: Float = 0f, val stays: Boolean = false,
) {
    private fun share(time: Float) = if (lasts == 0) (if (time >= at) 1f else -1f) else (time - at) / lasts

    fun alpha(time: Float): Float {
        val u = share(time)
        if (u < 0f || u >= 1f && !stays) return 0f
        return most * (if (comes > 0f) (u / comes).coerceAtMost(1f) else 1f) * (if (goes > 0f) ((1f - u) / goes).coerceIn(0f, 1f) else 1f)
    }

    fun place(time: Float) = ease.transform(share(time).coerceIn(0f, 1f)).let { Place(from.share + (to.share - from.share) * it, from.dp + (to.dp - from.dp) * it) }
}

/** The new line takes the old one's place along the cable, from the console's end or from the TV's. */
internal class Wipe(val at: Int, val lasts: Int, val fromConsole: Boolean) {
    fun done(time: Float) = Travel.transform(((time - at) / lasts).coerceIn(0f, 1f))
}

/** How the cable gets from what it showed, [was], to what it shows [now]; with no [was] it stands. Times in ms from its start. */
internal class Passage(
    val was: Cable?, val now: Cable, val lights: List<Light> = emptyList(), val wipe: Wipe? = null,
    /** The only celebration: a ring opens at each end as the answer leaves it and reaches it, and the glow swells once. */
    val celebratesAt: Int? = null,
    /** When the news reaches each end's circle. */
    val atConsole: Int = 0, val atTv: Int = 0,
) {
    private val sameShape = was == null || was.state == now.state
    val end: Int = maxOf(
        lights.maxOfOrNull { it.at + it.lasts } ?: 0,
        if (sameShape) 0 else if (wipe != null) wipe.at + wipe.lasts else FADE,
        if (celebratesAt != null) celebratesAt + PAINT - SWELL_BEFORE + SWELL else 0,
    )

    /** How much the still picture of [state] shows. */
    fun glow(state: NovaPanelState, time: Float): Float {
        if (sameShape) return 1f
        val u = wipe?.done(time) ?: (time / FADE).coerceIn(0f, 1f)
        return if (state == now.state) u else 1f - u
    }

    fun line(state: NovaPanelState, time: Float) = if (wipe != null) 1f else glow(state, time)

    /** The glow painted a second time, for the celebration. */
    fun swell(time: Float): Float {
        val u = (time - (celebratesAt ?: return 0f) - PAINT + SWELL_BEFORE) / SWELL
        return if (u <= 0f || u >= 1f) 0f else 0.55f * if (u < 0.22f) Land.transform(u / 0.22f) else 1f - Travel.transform((u - 0.22f) / 0.78f)
    }

    /** How far open the ring is at the console's end, or at the TV's; 0 and 1 are not there. */
    fun ring(tv: Boolean, time: Float) = celebratesAt?.let { ((time - it - (if (tv) PAINT - 100 else 0)) / RING).coerceIn(0f, 1f) } ?: 0f
}

private const val FADE = 400
private const val PAINT = 1200
private const val DASHES = 800
private const val RING = 800
private const val SWELL = 1400
private const val SWELL_BEFORE = 300
private const val ASKS_FOR = 400L

/** [cable] with nothing moving. [moves]: what goes along it does so apart from this, else it rests near the middle. */
internal fun still(cable: Cable, moves: Boolean = false) = Passage(
    null, cable,
    when (cable) {
        Cable.Newer -> listOf(Light(Glint.Offer, ByTv, stays = true))
        Cable.Waits -> listOf(Light(Glint.Held, ByConsole, stays = true))
        Cable.Asks -> if (moves) emptyList() else listOf(Light(Glint.Question, Place(0.5f), stays = true))
        Cable.Sends -> if (moves) emptyList() else listOf(Light(Glint.Sending, Place(0.46f), stays = true))
        else -> emptyList()
    },
)

/** One turn of what repeats, and the pause after it; null where nothing does. */
internal fun turn(cable: Cable): Pair<Passage, Long>? = when (cable) {
    Cable.Asks -> Passage(null, cable, listOf(Light(Glint.Question, AtTv, AtConsole, lasts = 1400, ease = Travel, most = 0.9f, comes = 0.14f, goes = 0.14f))) to 800L
    Cable.Sends -> Passage(null, cable, listOf(Light(Glint.Sending, AtTv, AtConsole, lasts = 1600, comes = 0.14f, goes = 0.08f))) to 0L
    else -> null
}

/** The console answered with its free space. */
internal fun reading(cable: Cable) = Passage(null, cable, still(cable).lights + Light(Glint.Reading, AtConsole, AtTv, lasts = 1800, ease = Travel, most = 0.8f, comes = 0.14f, goes = 0.14f))

/** From [was] to [now]; [running] is what was under way on the cable, seen at [time] of its own passage. */
internal fun passage(was: Cable, now: Cable, running: Light? = null, time: Float = 0f): Passage {
    val lights = mutableListOf<Light>()
    val seen = running?.takeIf { it.alpha(time) > 0f }
    val whole = now.state == NovaPanelState.Connected
    val sent = was == Cable.Sends && whole
    // What was sent finishes its way; anything else fades where it is.
    val arrives = if (sent) maxOf(120, ((seen?.place(time)?.share ?: 1f) * 700).toInt()) else 0
    if (sent) lights += Light(Glint.Sending, seen?.place(time) ?: AtTv, if (now == Cable.Waits) ByConsole else AtConsole, lasts = arrives, goes = if (now == Cable.Waits) 0f else 0.15f)
    else if (seen != null) lights += Light(seen.glint, seen.place(time), lasts = 200, most = seen.alpha(time), goes = 1f)
    still(was, moves = true).lights.forEach { lights += Light(it.glint, it.from, lasts = 200, goes = 1f) }
    val paints = whole && now != Cable.Waits && was.state != now.state
    if (paints) lights += Light(Glint.Reading, AtConsole, AtTv, arrives, PAINT, Travel, comes = 0.1f, goes = 0.1f)
    when (now) {
        Cable.Newer -> lights += Light(Glint.Offer, AtTv, ByTv, if (paints) arrives + PAINT else 300, 800, Land, stays = true)
        Cable.Waits -> {
            if (sent) lights += Light(Glint.Sending, ByConsole, at = arrives, lasts = 300, goes = 1f)
            lights += Light(Glint.Held, ByConsole, at = arrives, lasts = 500, comes = 1f, stays = true)
        }
        Cable.Silent, Cable.Failed -> lights += Light(if (now == Cable.Silent) Glint.Unheard else Glint.Broken, AtTv, AtBreak, 200, 1100, Land, comes = 0.1f, goes = 0.35f)
        else -> Unit
    }
    return Passage(
        was, now, lights,
        wipe = if (paints) Wipe(arrives, PAINT, fromConsole = true) else if (now == Cable.Off) Wipe(0, DASHES, fromConsole = false) else null,
        celebratesAt = arrives.takeIf { sent && now == Cable.On },
        atConsole = arrives, atTv = if (paints) arrives + PAINT - 100 else 0,
    )
}

/** The cable's one clock. Only drawing reads [time], and between movements nobody asks for a frame. */
internal class CableFilm(first: Cable) {
    var passage by mutableStateOf(still(first, moves = true))
        private set
    var time by mutableFloatStateOf(0f)
        private set

    /** Something moves, or repeats. */
    var moving by mutableStateOf(false)
        private set

    /** Shows what [target] says, one passage after the other, and a wave for each new [readings]. Ends only when cancelled. */
    suspend fun play(target: () -> Cable, readings: () -> Int) {
        var shown = target()
        var read = readings()
        passage = still(shown, moves = true) // back on the page: as it is, with nothing played again
        time = 0f
        while (true) {
            val turn = turn(shown)
            coroutineScope {
                moving = turn != null
                val again = turn?.let { (one, pause) ->
                    launch {
                        while (true) {
                            run(one) { withInfiniteAnimationFrameMillis(it) }
                            delay(pause)
                        }
                    }
                }
                snapshotFlow { target() != shown || turn == null && readings() != read }.first { it }
                again?.cancel()
            }
            var next = target()
            // An answer that comes at once is not worth the question's picture.
            if (next == Cable.Asks) next = withTimeoutOrNull(ASKS_FOR) { snapshotFlow(target).first { it != Cable.Asks } } ?: next
            moving = true
            if (next != shown) run(passage(shown, next, passage.lights.firstOrNull().takeIf { turn != null }, time)) { withFrameMillis(it) }
            else if (readings() != read && shown.state == NovaPanelState.Connected) run(reading(shown)) { withFrameMillis(it) }
            moving = false
            shown = next
            read = readings() // one that came meanwhile has had its wave
            passage = still(shown, moves = true)
        }
    }

    private suspend fun run(next: Passage, frame: suspend ((Long) -> Unit) -> Unit) {
        passage = next
        time = 0f
        var start = -1L
        while (time < next.end) frame { now ->
            if (start < 0) start = now
            time = (now - start).toFloat().coerceAtMost(next.end.toFloat())
        }
    }
}
