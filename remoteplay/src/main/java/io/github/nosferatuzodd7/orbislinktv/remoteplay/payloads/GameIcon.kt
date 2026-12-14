// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

/**
 * The running game's icon from an unlocked console's own FTP server: `/user/appmeta/<TITLEID>/icon0.png`, where a PS4
 * (GoldHEN) keeps it; a PS5 is asked the same path and may not have it. Never from the internet.
 */
object GameIcon {
    private val TITLE_ID = Regex("[A-Z]{4}[0-9]{5}")
    private val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())

    /** An icon is at most this big; a larger file is not one. */
    const val MAX_BYTES = 1 shl 20

    /** A title id as the console reports it (CUSA00001, PPSA01325); anything else is never put in a path. */
    fun isTitleId(id: String?): Boolean = id != null && TITLE_ID.matches(id)

    fun path(titleId: String): String? = titleId.takeIf(::isTitleId)?.let { "/user/appmeta/$it/icon0.png" }

    /** The icon's PNG bytes, or null when the console has none, does not answer or sends something else. */
    fun fetch(transport: PayloadTransport, titleId: String): ByteArray? {
        val path = path(titleId) ?: return null
        val bytes = runCatching { transport.fetch(path, MAX_BYTES) }.getOrNull() ?: return null
        return bytes.takeIf { it.size > PNG.size && it.copyOfRange(0, PNG.size).contentEquals(PNG) }
    }
}
