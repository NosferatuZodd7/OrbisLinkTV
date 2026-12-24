// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import java.nio.charset.StandardCharsets

/** An in-memory [PayloadTransport] for the engine/coordinator tests. */
class FakeTransport : PayloadTransport {
    val dirs = HashMap<String, List<FtpEntry>>()
    val files = HashMap<String, ByteArray>()

    /** Dir paths whose listing fails as if the folder/server did not answer (not final). */
    val unreachable = HashSet<String>()

    /** The server is gone: nothing is answered. */
    var gone = false
    val stored = LinkedHashMap<String, ByteArray>()
    val deleted = mutableListOf<String>()
    val fetched = mutableListOf<String>()

    fun dir(path: String, vararg entries: FtpEntry) { dirs[path] = entries.toList() }
    fun text(path: String, body: String) { files[path] = body.toByteArray(StandardCharsets.UTF_8) }

    override fun list(dir: String): List<FtpEntry> {
        if (gone || dir in unreachable) throw FtpException("not answering", final = false)
        return dirs[dir] ?: throw FtpException("no such folder", final = true, missing = true)
    }

    override fun fetch(path: String, maxBytes: Int): ByteArray {
        if (gone) throw FtpException("not answering")
        fetched.add(path)
        val bytes = files[path] ?: throw FtpException("no such file", final = true, missing = true)
        if (bytes.size > maxBytes) throw FtpException("too large", final = true)
        return bytes
    }

    /** Every STOR is done, and its answer lost. */
    var mutesStore = false

    override fun store(path: String, bytes: ByteArray) {
        if (gone) throw FtpException("not answering")
        stored[path] = bytes
        files[path] = bytes
        val parent = path.substringBeforeLast('/')
        val name = path.substringAfterLast('/')
        val list = dirs[parent]?.toMutableList() ?: mutableListOf()
        if (list.none { it.name == name }) list.add(FtpEntry(name, path, bytes.size.toLong()))
        dirs[parent] = list // a stored file shows up in later listings, like a real server
        if (mutesStore) throw FtpException("no answer")
    }

    /** The server says no to every DELE. */
    var refusesDelete = false

    override fun delete(path: String) {
        if (refusesDelete) throw FtpException("permission denied", final = true)
        if (files.remove(path) == null) throw FtpException("no such file", final = true)
        deleted.add(path)
        val parent = path.substringBeforeLast('/')
        dirs[parent]?.let { dirs[parent] = it.filterNot { e -> e.path == path } }
    }
}

/** A [LoaderSender] that records sends and answers success or refusal as told. */
class FakeLoader(private val accepts: Boolean) : LoaderSender {
    data class Sent(val host: String, val port: Int, val bytes: Int)
    val sends = mutableListOf<Sent>()
    override fun send(host: String, port: Int, bytes: ByteArray): LoaderResult {
        sends.add(Sent(host, port, bytes.size))
        return if (accepts) LoaderResult(sent = true) else LoaderResult(sent = false, error = "refused")
    }
}
