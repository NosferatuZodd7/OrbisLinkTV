// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.GameIcon
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Appearance
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The consoles' preview pictures, in the app's private storage only (never uploaded, never logged): the last screen
 * played on each console (a WebP about 640 px wide, `screen-<id>.webp`) and the icon of a game an unlocked console was
 * running (the console's own PNG, `icon-<TITLEID>.png`). Blocking file work: call it off the main thread.
 */
class PreviewStore(private val dir: File) {
    fun snapshot(consoleId: String) = File(dir, "screen-${key(consoleId)}.webp")

    fun icon(titleId: String?): File? = titleId?.takeIf(GameIcon::isTitleId)?.let { File(dir, "icon-$it.png") }

    /** Keeps [frame] (any size) as the console's last screen, scaled to [SNAPSHOT_WIDTH] wide. */
    fun saveSnapshot(consoleId: String, frame: Bitmap) {
        val scaled = if (frame.width == SNAPSHOT_WIDTH) frame else Bitmap.createScaledBitmap(frame, SNAPSHOT_WIDTH, SNAPSHOT_WIDTH * frame.height / frame.width, true)
        @Suppress("DEPRECATION") // WEBP_LOSSY is API 30; WEBP is lossy at quality < 100 before it
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        write(snapshot(consoleId)) { scaled.compress(format, SNAPSHOT_QUALITY, it) }
    }

    fun saveIcon(titleId: String, png: ByteArray) {
        val file = icon(titleId) ?: return
        write(file) { it.write(png) }
    }

    /** Forget console: its last screen goes with it. */
    fun deleteSnapshot(consoleId: String) {
        snapshot(consoleId).delete()
    }

    /** Settings turned "Save the last screen played" off: every console's last screen is deleted. */
    fun purgeSnapshots() {
        dir.listFiles { f -> f.name.startsWith("screen-") }?.forEach(File::delete)
    }

    /** What an appearance change asks of the stored pictures. */
    fun onAppearanceChange(old: Appearance, new: Appearance) {
        if (old.saveLastScreen && !new.saveLastScreen) purgeSnapshots()
    }

    // Written whole, then renamed: a reader never sees half a picture.
    private fun write(file: File, body: (java.io.OutputStream) -> Unit) {
        dir.mkdirs()
        val part = File(dir, file.name + ".part")
        runCatching {
            part.outputStream().use(body)
            if (!part.renameTo(file)) part.delete()
        }.onFailure { part.delete() }
    }

    companion object {
        const val SNAPSHOT_WIDTH = 640
        private const val SNAPSHOT_QUALITY = 70

        /** A file name part from a console id: its letters and digits, upper case; never a path. */
        fun key(consoleId: String) = consoleId.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.ifEmpty { "_" }

        fun create(context: Context) = PreviewStore(File(context.filesDir, "previews"))
    }
}

/** What a console's tile shows: the running game's icon, else its last screen, else the Orbit art. */
enum class TilePicture { GameIcon, LastScreen, Art }

fun tilePicture(hasIcon: Boolean, hasLastScreen: Boolean) = when {
    hasIcon -> TilePicture.GameIcon
    hasLastScreen -> TilePicture.LastScreen
    else -> TilePicture.Art
}

/** Protected content (the console said it cannot be shown) this recently, or now, is never kept. */
const val PROTECTED_WINDOW_MS = 10_000L

fun mayKeepFrame(blockedNow: Boolean, lastBlockedAtMs: Long?, nowMs: Long) =
    !blockedNow && (lastBlockedAtMs == null || nowMs - lastBlockedAtMs >= PROTECTED_WINDOW_MS)

/** The picture on [view]'s surface, [PreviewStore.SNAPSHOT_WIDTH] wide; null when there is none to copy. Main thread. */
suspend fun copyFrame(view: SurfaceView): Bitmap? {
    val (w, h) = view.width to view.height
    if (w <= 0 || h <= 0 || view.holder.surface?.isValid != true) return null
    val bitmap = Bitmap.createBitmap(PreviewStore.SNAPSHOT_WIDTH, maxOf(1, PreviewStore.SNAPSHOT_WIDTH * h / w), Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { done ->
        runCatching {
            PixelCopy.request(view, bitmap, { done.resume(bitmap.takeIf { _ -> it == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
        }.onFailure { done.resume(null) }
    }
}
