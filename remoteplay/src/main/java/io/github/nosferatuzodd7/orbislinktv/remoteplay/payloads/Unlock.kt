// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console

/** Whether a console runs a homebrew enabler, as its FTP server shows it (OrbisLink's `detectJailbreak`). */
sealed interface Unlock {
    /**
     * [name] is GoldHEN, etaHEN or nexHEN (from its folder in /data), or "HEN" for any other FTP server. [port] is where
     * its FTP server answered; [several] when /data holds the folders of more than one, so [name] may not be the one running.
     */
    data class Hen(val name: String, val version: String?, val port: Int = 2121, val several: Boolean = false) : Unlock

    /** No FTP server answered on the enabler's ports: only Remote Play. */
    data object RemotePlayOnly : Unlock
}

/** Interop by protocol only: the folder each enabler leaves in /data and the words of its FTP greeting. */
object UnlockDetect {
    val HENS = listOf("GoldHEN", "etaHEN", "nexHEN")
    const val OTHER = "HEN"

    /** The enabler whose folder is in a listing of /data, matched without case; null when none is. */
    fun henFolder(entries: List<FtpEntry>): String? = henFolders(entries).firstOrNull()

    private fun henFolders(entries: List<FtpEntry>): List<String> =
        entries.mapNotNull { entry -> HENS.firstOrNull { it.equals(entry.name, ignoreCase = true) } }.distinct()

    /**
     * The version the greeting gives right after [hen] ("220 GoldHEN v2.4b18 FTP" → "2.4b18"), as OrbisLink's
     * `henVersionInGreeting`: separators and a "v" skipped, then letters, digits and dots; it must start with a digit
     * and have a dot. Null otherwise.
     */
    fun versionInGreeting(greeting: String, hen: String): String? {
        if (hen.isEmpty()) return null
        val at = greeting.lowercase().indexOf(hen.lowercase())
        if (at < 0) return null
        var start = at + hen.length
        while (start < greeting.length && greeting[start] in " _-:") start++
        if (start < greeting.length && greeting[start] in "vV") start++
        var end = start
        while (end < greeting.length && (greeting[end].isLetterOrDigit() && greeting[end].code < 128 || greeting[end] == '.')) end++
        val version = greeting.substring(start, end).trimEnd('.')
        return version.takeIf { it.isNotEmpty() && it.first().isDigit() && '.' in it }
    }

    /** What a server that answered says: its greeting, and its /data listing (null when the listing failed). */
    fun detect(greeting: String, data: List<FtpEntry>?, port: Int = 2121): Unlock.Hen {
        val found = data?.let(::henFolders).orEmpty()
        val name = found.firstOrNull() ?: return Unlock.Hen(OTHER, null, port)
        return Unlock.Hen(name, versionInGreeting(greeting, name), port, several = found.size > 1)
    }
}

/** One FTP server's answer: its greeting and /data listing (null if the listing failed); null when nothing answered. */
fun interface FtpProbe {
    fun probe(host: String, port: Int): Pair<String, List<FtpEntry>?>?
}

/**
 * Asks a console's FTP ports, in order, which enabler it runs: a PS4's 2121; a PS5's 1337 (etaHEN), then 2121
 * (nexHEN), as the payload menu does. Blocking, with short timeouts: call it off the main thread, once per console per
 * discovery.
 */
class UnlockProbe(private val ftp: FtpProbe = FtpProbe(::probeFtp)) {
    fun probe(console: Console): Unlock {
        for (port in ports(console)) {
            val (greeting, data) = ftp.probe(console.address, port) ?: continue
            return UnlockDetect.detect(greeting, data, port)
        }
        return Unlock.RemotePlayOnly
    }

    companion object {
        fun ports(console: Console) = if (console.isPs5) listOf(1337, 2121) else listOf(2121)

        private fun probeFtp(host: String, port: Int): Pair<String, List<FtpEntry>?>? {
            val client = FtpClient(FtpClient.Config(host = host, port = port, connectTimeoutMs = 1_200, readTimeoutMs = 3_000))
            val data = try {
                client.list("/data/")
            } catch (e: FtpException) {
                null
            }
            return client.greeting?.let { it to data }
        }
    }
}
