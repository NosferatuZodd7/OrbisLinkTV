// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/** Whether a console runs a homebrew enabler, as its FTP server shows it (OrbisLink's `detectJailbreak`). */
sealed interface Unlock {
    /**
     * [name] is GoldHEN, etaHEN, nexHEN or OnionHEN, or "HEN" when it is not known which runs ([UnlockDetect.detect] decides).
     * [port] is where its FTP server answered. [installer] is the package installer that answered; null: none did.
     * [folderOnly]: only its folder in /data gives the name, nothing that runs now. [etahenLeft]: etaHEN's folder is there
     * and nothing says what runs. [ftpSilent]: only [installer] answered; [port] is then where its FTP server would be.
     * [maybeOnionhen]: etaHEN's name comes from port 1337, which OnionHEN's FTP plugin uses too, or from DPI v2, which only etaHEN
     * has but the shared cases treat alike; and OnionHEN's folder is in /data or /data was not read: the name stays, but nothing is written in etaHEN's folder.
     * [byPort]: nothing but port 1337 gives etaHEN's name.
     * [onionhenAlone]: one of those two answers, no greeting names etaHEN and /data has OnionHEN's folder and not etaHEN's: Payloads takes OnionHEN's loaders.
     */
    data class Hen(
        val name: String,
        val version: String?,
        val port: Int = 2121,
        val installer: PackageInstaller? = null,
        val folderOnly: Boolean = false,
        val etahenLeft: Boolean = false,
        val ftpSilent: Boolean = false,
        val maybeOnionhen: Boolean = false,
        val onionhenAlone: Boolean = false,
        val byPort: Boolean = false,
    ) : Unlock {
        /** Whether [name] is known to be what runs, and not only the likeliest. */
        val sure get() = !folderOnly && !maybeOnionhen && !byPort && name != UnlockDetect.OTHER
    }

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

    /** OnionHEN's plugin on the same port: its page names who runs, but it takes only files sent from a browser, so it is never [Unlock.Hen.installer]. */
    OnionhenPage(12800),

    /** Prospero Manager, a payload any jailbreak may run on a PS5, so it names none: used where no jailbreak's own installer answers. */
    Prospero(7070),

    /** The same beside [OnionhenPage], which still says who runs. */
    ProsperoUnderOnionhen(7070),
}

/**
 * Which enabler runs, by the rule OrbisLink on the PC follows too: who answers decides, never the folders in /data, which
 * outlive a restart. Interop by protocol only.
 */
object UnlockDetect {
    val HENS = listOf("GoldHEN", "etaHEN", "nexHEN", "OnionHEN")
    const val OTHER = "HEN"

    /** The enablers whose folders are in a listing of /data, matched without case; OnionHEN runs only on a PS5. */
    private fun henFolders(entries: List<FtpEntry>, ps5: Boolean): List<String> =
        entries.filter { it.isDirectory || it.isSymlink }.mapNotNull { entry -> HENS.firstOrNull { it.equals(entry.name, ignoreCase = true) } }.distinct().filter { ps5 || it != "OnionHEN" }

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
     * Whether nexHEN may run on a PS5 whose FTP server at [port] said this, so that it is asked on 9090: etaHEN's other installer, which may
     * listen there, shows a notification on the console at each connection. nexHEN's own server is on 2121 and names nobody; where 1337 answers,
     * etaHEN's port and OnionHEN's, only when its folder is there too, or [data] could not be listed.
     */
    fun mayBeNexhen(greeting: String, data: List<FtpEntry>?, port: Int): Boolean =
        henInGreeting(greeting) == null && (port != 1337 || data == null || "nexHEN" in henFolders(data, ps5 = true))

    /**
     * The one decision for the name, the version, the installer and the folder tools go to. In this order: the package
     * [installer] that answered, the FTP server's [greeting] (or its [port]: 1337 is etaHEN's, unless OnionHEN's folder is there: its FTP plugin uses it too), and only then the folders in
     * [data] (null when it could not be listed), which name one only when there is one.
     */
    fun detect(greeting: String, data: List<FtpEntry>?, port: Int = 2121, installer: PackageInstaller? = null, ps5: Boolean = false): Unlock.Hen {
        val greeted = henInGreeting(greeting)
        val folders = data?.let { henFolders(it, ps5) }.orEmpty()
        val name = when (installer) {
            PackageInstaller.NexhenPs4, PackageInstaller.NexhenPs5 -> "nexHEN"
            PackageInstaller.EtahenDpi2 -> "etaHEN"
            PackageInstaller.OnionhenPage, PackageInstaller.ProsperoUnderOnionhen -> "OnionHEN"
            // An app other enablers can run too.
            PackageInstaller.Rpi -> greeted.takeIf { it == "GoldHEN" }
            PackageInstaller.Prospero, null -> greeted ?: "etaHEN".takeIf { port == 1337 && "OnionHEN" !in folders }
        }
        val unnamed = installer == null || installer == PackageInstaller.Prospero
        val left = folders.singleOrNull().takeIf { name == null && (unnamed || it == "GoldHEN") }
        val version = greeted?.takeIf { it == name }?.let { versionInGreeting(greeting, it) }
        val maybeOnionhen = name == "etaHEN" && greeted != name && (data == null || "OnionHEN" in folders)
        val onionhenAlone = "OnionHEN" in folders && "etaHEN" !in folders && (maybeOnionhen || name == null && port == 1337)
        return Unlock.Hen(name ?: left ?: OTHER, version, port, installer.takeIf { it != PackageInstaller.OnionhenPage }, folderOnly = left != null, etahenLeft = name == null && "etaHEN" in folders, maybeOnionhen = maybeOnionhen, onionhenAlone = onionhenAlone, byPort = name == "etaHEN" && greeted != name && unnamed)
    }
}

/** One FTP server's answer: its greeting and /data listing (null if the listing failed); null when nothing answered. */
fun interface FtpProbe {
    fun probe(host: String, port: Int): Pair<String, List<FtpEntry>?>?
}

/**
 * Asks a console's FTP [ports] which enabler it runs, the first in order that answers; and [answering], which of its package installers answers. Blocking, with short
 * timeouts: call it off the main thread, once per console per discovery. What [answering] is given says whether nexHEN may run on a PS5,
 * and waits for the FTP server to tell.
 */
class UnlockProbe(private val answering: (Console, mayBeNexhen: () -> Boolean) -> PackageInstaller? = { _, _ -> null }, private val ftp: FtpProbe = FtpProbe(::probeFtp)) {
    fun probe(console: Console): Unlock {
        // Beside one another: a port that swallows what it is sent does not add its wait to the card's.
        val ports = ports(console).map { port -> beside { ftp.probe(console.address, port)?.let { (greeting, data) -> Triple(greeting, data, port) } } }
        fun served() = ports.firstNotNullOfOrNull { it.get() }
        val asked = beside { answering(console) { served()?.let { (greeting, data, port) -> UnlockDetect.mayBeNexhen(greeting, data, port) } ?: true } }
        val found = served()
        val installer = runCatching { asked.get() }.getOrNull()
        if (found != null) return found.let { (greeting, data, port) -> UnlockDetect.detect(greeting, data, port, installer, console.isPs5) }
        val alone = installer ?: return Unlock.RemotePlayOnly
        return UnlockDetect.detect("", null, if (alone in ON_1337) 1337 else 2121, alone, console.isPs5).copy(ftpSilent = true)
    }

    private fun <T> beside(ask: () -> T) = FutureTask(ask).also { thread(isDaemon = true, name = "console-probe") { it.run() } }

    companion object {
        private val ON_1337 = setOf(PackageInstaller.EtahenDpi2, PackageInstaller.OnionhenPage, PackageInstaller.ProsperoUnderOnionhen)

        /** Where a console's FTP server may be: a PS4's 2121; a PS5's 1337 (etaHEN, OnionHEN), 2121 (nexHEN), then those of servers run as a payload. */
        fun ports(console: Console) = ports(console.isPs5)
        fun ports(isPs5: Boolean) = if (isPs5) listOf(1337, 2121, 21, 2120) else listOf(2121)

        /** A client for each of [ports], for who tries them in turn: a PS5's with the look's limit to connect until one answers, or each that swallows it is a long wait. */
        fun servers(host: String, isPs5: Boolean) = ports(isPs5).map { FtpClient.Config(host = host, port = it).let { to -> FtpClient(if (isPs5) to.copy(firstConnectMs = CONNECT_MS) else to) } }

        private const val CONNECT_MS = 1_200

        private fun probeFtp(host: String, port: Int): Pair<String, List<FtpEntry>?>? {
            val client = FtpClient(FtpClient.Config(host = host, port = port, connectTimeoutMs = CONNECT_MS, readTimeoutMs = 3_000))
            val data = try {
                client.list("/data/")
            } catch (e: FtpException) {
                null
            }
            return client.greeting?.let { it to data }
        }
    }
}
