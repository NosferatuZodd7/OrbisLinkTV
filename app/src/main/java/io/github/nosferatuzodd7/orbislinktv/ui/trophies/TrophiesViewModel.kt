// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.BuildConfig
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.trophies.FtpTrophyFiles
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyFtp
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyImages
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyPicture
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyStep
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyVault
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * What the vault's screens show: the console being read ([Reading.step]: what is read now, once known), or what came of
 * it. While only what was not read is asked for again, [Reading.kept] is what was; [Done.first] is the read it goes back
 * to, so the screens know the lists for the same ones and keep the viewer's place in them.
 */
sealed interface TrophiesState {
    data class Reading(val step: TrophyStep? = null, val kept: Done? = null) : TrophiesState
    data class Done(val read: TrophyRead, val first: TrophyRead = read) : TrophiesState

    /** The console is no longer unlocked: the vault closes, and its card says why. */
    data object Closed : TrophiesState
}

/** A picture of the console's: a trophy set's, or one of its trophies'. */
data class TrophyArt(val set: String, val trophy: Int? = null)

/** Where the screens get their pictures: [cached] at once, [load] off the main thread; null when there is none. */
interface TrophyPictures {
    fun cached(art: TrophyArt): ImageBitmap?
    suspend fun load(art: TrophyArt): ImageBitmap?
}

/**
 * One console's Trophy Vault: reads it once when made, over the FTP the Payloads page uses, and its pictures one at a
 * time as cards come on screen. Everything stays in memory and goes with this; nothing is written on the console, and no
 * user name or ID is logged (docs/design.md, "Trophy Vault").
 */
class TrophiesViewModel(
    console: Console,
    /** For the PS4 list's copy, deleted once read: the app's cache folder. */
    cacheDir: File,
    ftp: TrophyFtp = FtpTrophyFiles.forConsole(console.address, console.isPs5),
    ps5Enabled: Boolean = BuildConfig.PS5_TROPHIES_ENABLED,
    language: String = Locale.getDefault().toLanguageTag(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Asked when the console stops answering, before saying so. */
    private val stillUnlocked: suspend () -> Boolean = { true },
) : ViewModel(), TrophyPictures {
    internal val isPs5 = console.isPs5
    private val vault = TrophyVault(ftp, cacheDir, isPs5, ps5Enabled, language)
    private val images = TrophyImages(ftp, isPs5, ps5Enabled, language)

    private val _state = MutableStateFlow<TrophiesState>(TrophiesState.Reading())
    val state: StateFlow<TrophiesState> = _state.asStateFlow()

    // One at a time, in the order the cards ask: :trophies reads one at a time anyway, and a card waiting here can still leave.
    private val onePicture = io.limitedParallelism(1)
    private val pictures = LruCache<TrophyArt, ImageBitmap>(48) // a few screens' worth
    private val none = ConcurrentHashMap.newKeySet<TrophyArt>()

    private var reading: Job? = null
    private var asking: Deferred<Boolean>? = null
    private var retried: TrophiesState? = null // what the last Try again over a list came to

    init {
        refresh()
    }

    /**
     * Reads the console (again): only what was not read, when some of it was, and what was stays shown whatever comes of
     * it. Leaving the vault stops the read at its next step.
     */
    fun refresh() {
        val now = _state.value
        val kept = (now as? TrophiesState.Reading)?.kept ?: (now as? TrophiesState.Done)?.takeIf { (it.read as? TrophyRead.Users)?.users.orEmpty().any { user -> user.skipped > 0 } }
        _state.value = TrophiesState.Reading(kept = kept)
        reading?.cancel()
        reading = viewModelScope.launch {
            val read = withContext(io) {
                val onStep = { step: TrophyStep ->
                    ensureActive()
                    _state.value = TrophiesState.Reading(step, kept)
                }
                if (kept == null) vault.read(onStep) else vault.readAgain(kept.read as TrophyRead.Users, onStep)
            }
            val shown = when {
                read != TrophyRead.ConsoleLost -> kept?.copy(read = read) ?: TrophiesState.Done(read)
                !unlocked() -> TrophiesState.Closed
                else -> kept?.takeIf { (it.read as TrophyRead.Users).users.any { user -> user.games.isNotEmpty() } } ?: TrophiesState.Done(TrophyRead.ConsoleLost)
            }
            if (kept != null) retried = shown
            _state.value = shown
        }
    }

    /** One question at a time, whoever asks: the read and the pictures may lose the console together. */
    private suspend fun unlocked(): Boolean {
        val answer = asking?.takeIf { it.isActive } ?: viewModelScope.async { stillUnlocked() }.also { asking = it }
        return answer.await()
    }

    /**
     * The console lost for a picture, whose card may leave before the answer. A read under way, or begun since, says what
     * is shown; the list Try again left stays, and any other gives way to the lost console's page.
     */
    private suspend fun pictureLost() {
        val shown = _state.value as? TrophiesState.Done ?: return
        viewModelScope.launch {
            val next = if (!unlocked()) TrophiesState.Closed else if (shown == retried) shown else TrophiesState.Done(TrophyRead.ConsoleLost)
            _state.compareAndSet(shown, next)
        }.join()
    }

    override fun cached(art: TrophyArt): ImageBitmap? = pictures[art]

    /** A card that leaves the screen cancels its request, so a fast scroll only asks for what it stops on. */
    override suspend fun load(art: TrophyArt): ImageBitmap? {
        cached(art)?.let { return it }
        if (art in none) return null
        val answer = withContext(onePicture) {
            var picture = ask(art)
            // Once more before giving the console up: one lost connection is not a console that is gone.
            if (picture == TrophyPicture.ConsoleLost) picture = ask(art)
            val image = (picture as? TrophyPicture.Png)?.let { decodePicture(it.bytes) }
            if (image != null) pictures.put(art, image) else if (picture != TrophyPicture.ConsoleLost) none += art
            picture
        }
        if (answer == TrophyPicture.ConsoleLost) pictureLost()
        return cached(art)
    }

    private fun ask(art: TrophyArt): TrophyPicture =
        if (art.trophy == null) images.gameIcon(art.set) else images.trophyImage(art.set, art.trophy)
}

/** The console's PNG, no larger than the screens show it; null when it does not decode or claims an absurd size. */
internal fun decodePicture(png: ByteArray): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
    val side = maxOf(bounds.outWidth, bounds.outHeight)
    if (minOf(bounds.outWidth, bounds.outHeight) < 1 || side > 4096) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (side / inSampleSize > MAX_SIDE) inSampleSize *= 2
    }
    BitmapFactory.decodeByteArray(png, 0, png.size, options)?.asImageBitmap()
}.getOrNull()

private const val MAX_SIDE = 320
