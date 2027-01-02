// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import io.github.nosferatuzodd7.orbislinktv.updater.Failure
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONObject

/**
 * A store's list as it is shown: [offline] when it is the last good copy kept, fetched at [keptAt] (the clock's
 * milliseconds); [error] why the store's own was not used.
 */
data class StoreList<T>(val apps: List<T>, val offline: Boolean = false, val error: StoreException? = null, val keptAt: Long = 0)

internal fun hexOf(algorithm: String, bytes: ByteArray): String = hex(MessageDigest.getInstance(algorithm).digest(bytes))

internal fun randomHex(bytes: Int): String = hex(ByteArray(bytes).also(SecureRandom()::nextBytes))

internal fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

/** Four capitals and five digits: safe as a folder name on the console too. */
internal fun plainTitleId(id: String) = Regex("[A-Z]{4}[0-9]{5}").matches(id)

/** A field that is text; "" for a missing one, null or anything else. */
internal fun JSONObject.text(key: String): String = opt(key) as? String ?: ""

/** Runs a download; what goes wrong in it is [failure], except an address that is not https. */
internal fun <T> online(failure: StoreFailure, block: () -> T): T = try {
    block()
} catch (e: UpdateException) {
    throw StoreException(if (e.failure == Failure.HOST_NOT_ALLOWED) StoreFailure.NotHttps else failure)
} catch (_: IOException) {
    throw StoreException(failure)
}

/** Written whole or not at all, so a copy that was good stays good when the TV is switched off in the middle. */
internal fun File.replaceWith(bytes: ByteArray) {
    parentFile?.mkdirs()
    val part = File("$path.part")
    part.outputStream().use { it.write(bytes); it.fd.sync() }
    if (!part.renameTo(this)) throw IOException("cannot rename ${part.name}")
}

/** Both stores' downloads go through these; tests give their own [Downloader]s. */
internal fun catalogueWeb(appVersion: String) = Downloader(allowedHosts = null, userAgent = "OrbisLink TV/$appVersion")

/** PKG-Zone only answers the hb-store clients' name (OrbisLink's `kHbStoreAgent`). */
internal fun packagesWeb() = Downloader(allowedHosts = null, userAgent = "StoreHAX")

/**
 * [url] from its first byte to its last as one stream: a connection that breaks is picked up where it stopped, as the
 * PC does, up to [tries] times without a byte in between. An end before the size the server gave is a break too.
 */
internal class SteadyDownload(
    private val web: Downloader,
    private val url: String,
    private val tries: Int = 4,
    private val pause: (Long) -> Unit = Thread::sleep,
) : InputStream() {
    private var body = online(StoreFailure.DownloadBroke) { web.body(url) }
    private var at = 0L
    private var failed = 0

    /** The file's size; -1 when the server does not say. */
    val total: Long = body.total

    override fun read(): Int = throw UnsupportedOperationException("read in blocks")

    override fun read(into: ByteArray, offset: Int, length: Int): Int {
        while (true) {
            val n = try {
                body.input.read(into, offset, length)
            } catch (_: IOException) {
                -1
            }
            if (n > 0) {
                at += n
                failed = 0
                return n
            }
            if (at == total || (n < 0 && total < 0)) return -1
            reopen()
        }
    }

    private fun reopen() {
        while (true) {
            body.close()
            if (total < 0 || ++failed >= tries) throw StoreException(StoreFailure.DownloadBroke)
            pause(1_000L shl (failed - 1))
            try {
                body = web.body(url, "$at-")
            } catch (_: UpdateException) {
                continue
            } catch (_: IOException) {
                continue
            }
            if (body.total != total) throw StoreException(StoreFailure.DownloadBroke) // another file by now
            return
        }
    }

    override fun close() = body.close()
}
