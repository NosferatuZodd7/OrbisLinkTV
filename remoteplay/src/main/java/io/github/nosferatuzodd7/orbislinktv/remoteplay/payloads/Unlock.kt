// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/** Whether a console runs a homebrew enabler, as its FTP server shows it (OrbisLink's `detectJailbreak`). */
sealed interface Unlock {
    /**
     * [name] is GoldHEN, etaHEN or nexHEN, or "HEN" when it is not known which runs ([UnlockDetect.detect] decides).
     * [port] is where its FTP server answered. [installer] is the package installer that answered; null: none did.
     * [folderOnly]: only its folder in /data gives the name, nothing that runs now. [etahenLeft]: etaHEN's folder is there
     * and nothing says what runs. [ftpSilent]: only [installer] answered; [port] is then where its FTP server would be.
     */
    data class Hen(
        val name: String,
        val version: String?,
        val port: Int = 2121,
        val installer: PackageInstaller? = null,
        val folderOnly: Boolean = false,
        val etahenLeft: Boolean = false,
        val ftpSilent: Boolean = false,
    ) : Unlock

    /** Neither an FTP server nor a package installer answered on the enabler's ports: only Remote Play. */
    data object RemotePlayOnly : Unlock
}

/** The package installers the Store speaks to, with the port each listens on (OrbisLink's docs/PROVIDERS.md). */
enum class PackageInstaller(val port: Int) {
    /** flatz's Remote Package Installer, an app open on a PS4: takes addresses only, and can uninstall. */
    Rpi(12800),
    NexhenPs4(12800),
    NexhenPs5(9090),

    /** etaHEN's Direct Package Installer v2, off until the user turns it on (`DPI_v2=1`). */
    EtahenDpi2(12800),
}

/**
 * Which enabler runs, by the rule OrbisLink on the PC follows too: who answers decides, never the folders in /data, which
 * outlive a restart. Interop by protocol only.
 */
object UnlockDetect {
    val HENS = listOf("GoldHEN", "etaHEN", "nexHEN")
    const val OTHER = "HEN"

    /** The enabler whose folder is in a listing of /data, matched without case; null when none is. */
    fun henFolder(entries: List<FtpEntry>): String? = henFolders(entries).firstOrNull()

    private fun henFolders(entries: List<FtpEntry>): List<String> =
        entries.filter { it.isDirectory || it.isSymlink }.mapNotNull { entry -> HENS.firstOrNull { it.equals(entry.name, ignoreCase = true) } }.distinct()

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

    private val GREETED = Regex("220[ -].*?(?<![a-z])(goldhen|etahen)(?![a-z]).*")

    /** The enabler the greeting's first line names, as a whole word; ftpsrv, which several run, names none. */
    private fun henInGreeting(greeting: String): String? {
        val line = greeting.lineSequence().first().lowercase()
        if ("ftpsrv.elf" in line) return null
        val word = GREETED.matchEntire(line)?.groupValues?.get(1) ?: return null
        return HENS.first { it.lowercase() == word }
    }

    /**
     * The one decision for the name, the version, the installer and the folder tools go to. In this order: the package
     * [installer] that answered, the FTP server's [greeting] (or its [port]: 1337 is etaHEN's), and only then the folders in
     * [data] (null when it could not be listed), which name one only when there is one.
     */
    fun detect(greeting: String, data: List<FtpEntry>?, port: Int = 2121, installer: PackageInstaller? = null): Unlock.Hen {
        val greeted = henInGreeting(greeting)
        val folders = data?.let(::henFolders).orEmpty()
        val name = when (installer) {
            PackageInstaller.NexhenPs4, PackageInstaller.NexhenPs5 -> "nexHEN"
            PackageInstaller.EtahenDpi2 -> "etaHEN"
            // An app other enablers can run too.
            PackageInstaller.Rpi -> greeted.takeIf { it == "GoldHEN" }
            null -> greeted ?: "etaHEN".takeIf { port == 1337 }
        }
        val left = folders.singleOrNull().takeIf { name == null && (installer == null || it == "GoldHEN") }
        val version = greeted?.takeIf { it == name }?.let { versionInGreeting(greeting, it) }
        return Unlock.Hen(name ?: left ?: OTHER, version, port, installer, folderOnly = left != null, etahenLeft = name == null && "etaHEN" in folders)
    }
}

/** One FTP server's answer: its greeting and /data listing (null if the listing failed); null when nothing answered. */
fun interface FtpProbe {
    fun probe(host: String, port: Int): Pair<String, List<FtpEntry>?>?
}

/**
 * Asks a console's FTP ports, in order, which enabler it runs: a PS4's 2121; a PS5's 1337 (etaHEN), then 2121
 * (nexHEN), as the payload menu does; and [answering], which of its package installers answers. Blocking, with short
 * timeouts: call it off the main thread, once per console per discovery.
 */
class UnlockProbe(private val answering: (Console) -> PackageInstaller? = { null }, private val ftp: FtpProbe = FtpProbe(::probeFtp)) {
    fun probe(console: Console): Unlock {
        // Beside the FTP server, not after it: a port that swallows what it is sent does not add its wait to the card's.
        val asked = FutureTask { answering(console) }
        thread(isDaemon = true, name = "installer-probe") { asked.run() }
        fun installer() = runCatching { asked.get() }.getOrNull()
        for (port in ports(console)) {
            val (greeting, data) = ftp.probe(console.address, port) ?: continue
            return UnlockDetect.detect(greeting, data, port, installer())
        }
        val alone = installer() ?: return Unlock.RemotePlayOnly
        return UnlockDetect.detect("", null, if (alone == PackageInstaller.EtahenDpi2) 1337 else 2121, alone).copy(ftpSilent = true)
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
