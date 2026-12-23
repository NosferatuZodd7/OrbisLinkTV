package io.github.nosferatuzodd7.orbislinktv.updater

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One canned answer per URL, ranges ("a-b", "a-") included; anything else is a 404. Records every URL and User-Agent. */
class FakeWeb {
    sealed interface Answer {
        data class Body(val bytes: ByteArray) : Answer
        data class Redirect(val location: String) : Answer
        data class Status(val code: Int) : Answer
    }

    private val answers = mutableMapOf<String, Answer>()
    val asked = mutableListOf<String>()
    val agents = mutableListOf<String>()

    fun body(url: String, text: String) = apply { answers[url] = Answer.Body(text.toByteArray()) }
    fun body(url: String, bytes: ByteArray) = apply { answers[url] = Answer.Body(bytes) }
    fun redirect(url: String, location: String) = apply { answers[url] = Answer.Redirect(location) }
    fun status(url: String, code: Int) = apply { answers[url] = Answer.Status(code) }

    fun open(url: URL): HttpURLConnection {
        asked += url.toString()
        return Connection(url, answers[url.toString()] ?: Answer.Status(404))
    }

    val downloader get() = Downloader(open = ::open)

    private inner class Connection(url: URL, private val answer: Answer) : HttpURLConnection(url) {
        private fun range(size: Int): IntRange? = getRequestProperty("Range")?.removePrefix("bytes=")?.split('-')
            ?.let { (from, to) -> from.toInt()..(to.toIntOrNull() ?: (size - 1)) }

        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getResponseCode() = when (answer) {
            is Answer.Body -> (if (range(answer.bytes.size) != null) 206 else 200).also { agents += getRequestProperty("User-Agent") }
            is Answer.Redirect -> 302
            is Answer.Status -> answer.code
        }
        override fun getHeaderField(name: String?): String? =
            when {
                name == "Location" && answer is Answer.Redirect -> answer.location
                name == "Content-Length" && answer is Answer.Body -> "${answer.bytes.size}"
                name == "Content-Range" && answer is Answer.Body -> range(answer.bytes.size)?.let { "bytes ${it.first}-${it.last}/${answer.bytes.size}" }
                else -> null
            }
        override fun getInputStream(): InputStream =
            (answer as Answer.Body).bytes.let { ByteArrayInputStream(range(it.size)?.let { r -> it.sliceArray(r) } ?: it) }
    }
}

class FakeInspector(
    var installedFacts: ApkFacts,
    var archiveFacts: ApkFacts?,
) : ApkInspector {
    override fun installed() = installedFacts
    override fun archive(file: File) = archiveFacts
}

fun sha256(bytes: ByteArray): String = Hex.of(MessageDigest.getInstance("SHA-256").digest(bytes))

const val PACKAGE = "io.github.nosferatuzodd7.orbislinktv"
val CERT = "ab".repeat(32)
val OTHER_CERT = "cd".repeat(32)
