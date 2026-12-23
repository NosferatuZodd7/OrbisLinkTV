package io.github.nosferatuzodd7.orbislinktv.updater

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The only hosts the updater talks to: the API, release pages and where GitHub redirects asset downloads. */
val GITHUB_HOSTS = setOf(
    "api.github.com",
    "github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
)

data class Downloaded(val file: File, val sha256: String, val size: Long)

/**
 * HTTPS GETs that follow redirects by hand, so every hop is checked against [allowedHosts], and stop at a size limit.
 * [allowedHosts] null is any host, still https only: for a file whose hash the caller knows beforehand (the Store's).
 * Blocking: call from a background dispatcher.
 */
class Downloader(
    private val allowedHosts: Set<String>? = GITHUB_HOSTS,
    private val userAgent: String = "OrbisLinkTV-updater",
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    fun text(url: String, limit: Int = 4 shl 20): String = String(bytes(url, limit), Charsets.UTF_8)

    fun bytes(url: String, limit: Int): ByteArray = get(url) { input ->
        val bytes = input.readNBytesCompat(limit + 1)
        if (bytes.size > limit) throw UpdateException(Failure.TOO_LARGE, "$url is over $limit bytes")
        bytes
    }

    /** An answer being read; [total] is the whole file's size (not the range's), -1 when the server does not say. */
    class Body(val input: InputStream, val total: Long, private val conn: HttpURLConnection) : Closeable {
        override fun close() = conn.disconnect()
    }

    /** [url] opened to be read as it arrives; [range] ("0-3", "100-", "-22") must be answered as a range (206). */
    fun body(url: String, range: String? = null): Body {
        val conn = connect(url, range, streamed = true)
        try {
            if (range != null && conn.responseCode != 206) throw UpdateException(Failure.NETWORK, "no ranges from ${conn.url.host}")
            val total = if (range == null) conn.getHeaderField("Content-Length") else conn.getHeaderField("Content-Range")?.substringAfterLast('/')
            return Body(conn.inputStream, total?.trim()?.toLongOrNull() ?: -1, conn)
        } catch (e: Exception) {
            conn.disconnect()
            throw e
        }
    }

    /** Writes [url] to [dest] through `dest.part`, hashing as it goes; more than [maxSize] bytes aborts. */
    fun file(url: String, dest: File, maxSize: Long): Downloaded = get(url) { input ->
        val part = File(dest.path + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        try {
            part.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    if (size > maxSize) throw UpdateException(Failure.TOO_LARGE, "$url is over $maxSize bytes")
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
                out.fd.sync()
            }
            if (!part.renameTo(dest)) throw IOException("cannot rename ${part.name}")
        } catch (e: Exception) {
            part.delete()
            throw e
        }
        Downloaded(dest, Hex.of(digest.digest()), size)
    }

    private fun <T> get(url: String, read: (InputStream) -> T): T {
        val conn = connect(url, null, streamed = false)
        try {
            return conn.inputStream.use(read)
        } finally {
            conn.disconnect()
        }
    }

    /** The connection that answered 2xx, after the redirects; the caller disconnects it. */
    private fun connect(start: String, range: String?, streamed: Boolean): HttpURLConnection {
        var url = URL(start)
        repeat(MAX_REDIRECTS + 1) {
            if (url.protocol != "https" || (allowedHosts != null && url.host !in allowedHosts))
                throw UpdateException(Failure.HOST_NOT_ALLOWED, "${url.protocol}://${url.host}")
            val conn = open(url)
            var answered = false
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", userAgent)
                conn.setRequestProperty("Accept", if (url.host == "api.github.com") "application/vnd.github+json" else "*/*")
                if (range != null) conn.setRequestProperty("Range", "bytes=$range")
                // The size and the ranges are the file's: Android would otherwise ask for gzip by itself.
                if (streamed) conn.setRequestProperty("Accept-Encoding", "identity")
                val code = try {
                    conn.responseCode
                } catch (e: IOException) {
                    throw UpdateException(Failure.NETWORK, e.message ?: "no answer")
                }
                when (code) {
                    in 200..299 -> return conn.also { answered = true }
                    in 300..399 -> {
                        val location = conn.getHeaderField("Location")
                            ?: throw UpdateException(Failure.NETWORK, "redirect without Location")
                        url = URL(url, location)
                    }
                    else -> throw UpdateException(Failure.NETWORK, "HTTP $code from ${url.host}", status = code)
                }
            } finally {
                if (!answered) conn.disconnect()
            }
        }
        throw UpdateException(Failure.NETWORK, "too many redirects")
    }

    private companion object {
        const val MAX_REDIRECTS = 5
    }
}

// InputStream.readNBytes is API 33+; minSdk is 28.
private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
