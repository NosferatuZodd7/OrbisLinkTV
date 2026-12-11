package io.github.nosferatuzodd7.orbislinktv.updater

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
 * Blocking: call from a background dispatcher.
 */
class Downloader(
    private val allowedHosts: Set<String> = GITHUB_HOSTS,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    fun text(url: String, limit: Int = 4 shl 20): String = get(url) { input ->
        val bytes = input.readNBytesCompat(limit + 1)
        if (bytes.size > limit) throw UpdateException(Failure.TOO_LARGE, "$url is over $limit bytes")
        String(bytes, Charsets.UTF_8)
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

    private fun <T> get(start: String, read: (InputStream) -> T): T {
        var url = URL(start)
        repeat(MAX_REDIRECTS + 1) {
            if (url.protocol != "https" || url.host !in allowedHosts)
                throw UpdateException(Failure.HOST_NOT_ALLOWED, "${url.protocol}://${url.host}")
            val conn = open(url)
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", "OrbisLinkTV-updater")
                conn.setRequestProperty("Accept", if (url.host == "api.github.com") "application/vnd.github+json" else "*/*")
                val code = try {
                    conn.responseCode
                } catch (e: IOException) {
                    throw UpdateException(Failure.NETWORK, e.message ?: "no answer")
                }
                when (code) {
                    in 200..299 -> return conn.inputStream.use(read)
                    in 300..399 -> {
                        val location = conn.getHeaderField("Location")
                            ?: throw UpdateException(Failure.NETWORK, "redirect without Location")
                        url = URL(url, location)
                    }
                    else -> throw UpdateException(Failure.NETWORK, "HTTP $code from ${url.host}")
                }
            } finally {
                conn.disconnect()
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
