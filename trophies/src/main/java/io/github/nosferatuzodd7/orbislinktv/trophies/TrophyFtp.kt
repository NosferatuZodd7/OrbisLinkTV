// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockProbe
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Everything the Trophy Vault may do on a console's FTP: list a folder, ask a file's size, read a file. There is no
 * write of any kind (docs/design.md, "Trophy Vault": read-only, enforced); `TrophyFtpReadOnlyTest` fails if one appears
 * here or in [FtpTrophyFiles], or if a write command ever reaches the server.
 *
 * Errors are [FtpException]s: `final` (the server answered no: no such file, refused), or not final (the console stopped
 * answering). Every size is capped by the caller.
 */
interface TrophyFtp {
    /** The folder's entries (symlinks and unsafe names dropped); [FtpException.missing] when it does not exist. */
    fun list(dir: String): List<FtpEntry>

    /** The file's size, or null when the server gives none (no such file). */
    fun size(path: String): Long?

    /** The whole file, failing if it is larger than [maxBytes]. */
    fun read(path: String, maxBytes: Int): ByteArray

    /** Up to [length] bytes from [offset] (fewer at the end of the file). */
    fun readRange(path: String, offset: Long, length: Int): ByteArray

    /**
     * The whole file copied into [target] on this device, failing if it is larger than [maxBytes]. An [IOException] that
     * is not an [FtpException] is this device's (no room), not the console's.
     */
    fun readToFile(path: String, target: File, maxBytes: Long)
}

/**
 * [TrophyFtp] over the TV's [FtpClient], the one the Payloads page uses: the first of [candidates] that answers is
 * kept, as there (a PS5's server is on 1337 under etaHEN, on 2121 under nexHEN/ftpsrv). Only the client's read
 * operations are called.
 */
class FtpTrophyFiles(private val candidates: List<FtpClient>) : TrophyFtp {
    @Volatile private var chosen: FtpClient? = null

    // shortcut: the same choice as remoteplay's FirstAnsweringTransport, which only takes a PayloadTransport (that one
    // writes); merge them if a third user appears.
    private fun <T> run(op: (FtpClient) -> T): T {
        chosen?.let { return op(it) }
        var last: FtpException? = null
        for (candidate in candidates) {
            try {
                return op(candidate).also { chosen = candidate }
            } catch (e: FtpException) {
                if (e.final) throw e.also { chosen = candidate }
                last = e
            }
        }
        throw last ?: FtpException("no FTP server")
    }

    override fun list(dir: String): List<FtpEntry> = run { it.list(dir) }

    override fun size(path: String): Long? = run { it.size(path) }

    override fun read(path: String, maxBytes: Int): ByteArray = run { it.fetch(path, maxBytes) }

    override fun readRange(path: String, offset: Long, length: Int): ByteArray = run { it.fetchRange(path, offset, length) }

    override fun readToFile(path: String, target: File, maxBytes: Long) = run { client ->
        LocalCopy(target).use { copy ->
            try { client.download(path, copy, maxBytes) } catch (e: FtpException) { throw copy.failure ?: e }
        }
    }

    // FtpClient reports any IOException as the console's; this keeps the ones writing the copy apart.
    private class LocalCopy(file: File) : FileOutputStream(file) {
        var failure: IOException? = null

        override fun write(b: ByteArray, off: Int, len: Int) =
            try { super.write(b, off, len) } catch (e: IOException) { failure = e; throw e }
    }

    companion object {
        /** The servers the Payloads page uses for [host]. */
        fun forConsole(host: String, isPs5: Boolean): FtpTrophyFiles =
            FtpTrophyFiles(ports(isPs5).map { FtpClient(FtpClient.Config(host = host, port = it)) })

        internal fun ports(isPs5: Boolean): List<Int> = UnlockProbe.ports(isPs5)
    }
}
