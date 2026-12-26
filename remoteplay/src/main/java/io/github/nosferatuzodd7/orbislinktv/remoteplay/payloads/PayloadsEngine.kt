// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Kind
import java.nio.charset.StandardCharsets

/** Why running a payload could not be done. */
enum class RunFailure {
    /** No loader of the console's activator takes this file. */
    NOT_SUPPORTED,

    /** Nothing listens on the port of the loader this file needs, or it did not answer. */
    PORT_CLOSED,

    /** The loader took the connection, and not the whole file. */
    CUT,

    /** The file could not be read from the console (gone, or larger than the limit). */
    FETCH,

    /** The console did not say who it is, or is another one. */
    NO_ANSWER,
}

sealed interface ExecuteResult {
    object Sent : ExecuteResult
    data class Failed(val why: RunFailure) : ExecuteResult
}

sealed interface BootResult {
    data class Changed(val on: Boolean) : BootResult

    /** This folder has no way to start a file at boot. */
    object NotSupported : BootResult

    /** The console could not be reached to change the boot setting. */
    object Failed : BootResult
}

/**
 * Does the real work of the payload menu over a [PayloadTransport] (FTP) and a [LoaderSender] (loader ports): list what
 * is on the console, fetch a file and send it to its loader, and turn a file's boot setting on or off with each
 * activator's own mechanism. Blocking and backend-agnostic, so it is driven from a coroutine in [PayloadsCoordinator]
 * and tested on the JVM against fakes. No logging: console addresses never pass through here.
 */
class PayloadsEngine(
    private val kind: Kind,
    private val host: String,
    transport: PayloadTransport,
    private val loader: LoaderSender,
    /** A payload must be no bigger than this to be sent (they are small; this stops a huge file eating memory). */
    private val maxExecuteBytes: Int = 16 shl 20,
    private val maxConfigBytes: Int = 1 shl 20,
    /** For sure ([io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository.isStill]). Blocking. */
    private val isStill: () -> Boolean = { true },
) {
    private val transport: PayloadTransport = SureChanges(transport, isStill)

    /** [hen]: the enabler that answers on the console now ([Unlock.Hen.name]); null when none said its name. */
    fun loadCatalog(hen: String? = null): Catalog = PayloadCatalog.load(kind, transport, maxConfigBytes, hen)

    /** Fetches the file over FTP and sends it to its loader port. */
    fun execute(item: PayloadItem): ExecuteResult {
        val port = item.port ?: return ExecuteResult.Failed(RunFailure.NOT_SUPPORTED)
        val bytes = try {
            transport.fetch(item.path, maxExecuteBytes)
        } catch (e: FtpException) {
            return ExecuteResult.Failed(RunFailure.FETCH)
        }
        if (!isStill()) return ExecuteResult.Failed(RunFailure.NO_ANSWER) // reading it may have taken long
        val result = loader.send(host, port, bytes)
        return if (result.sent) ExecuteResult.Sent else ExecuteResult.Failed(if (result.opened) RunFailure.CUT else RunFailure.PORT_CLOSED)
    }

    /** Turns [item]'s start-at-boot on or off, with the mechanism its folder uses. */
    fun setBoot(item: PayloadItem, on: Boolean): BootResult {
        return when (item.bootMechanism) {
            AutoStart.NONE -> BootResult.NotSupported
            AutoStart.MARKER -> marker(item, on)
            AutoStart.LIST, AutoStart.INI -> config(item, on)
        }
    }

    private fun marker(item: PayloadItem, on: Boolean): BootResult {
        val path = item.path + MARKER_SUFFIX
        return try {
            if (on) transport.store(path, ByteArray(0)) else transport.delete(path)
            BootResult.Changed(on)
        } catch (e: FtpException) {
            // Turning a marker off that is already gone is success; a refusal alone does not say that it is.
            if (!on && e.final && absent(path)) BootResult.Changed(false) else BootResult.Failed
        }
    }

    private fun absent(path: String) = try {
        transport.fetch(path, maxConfigBytes)
        false
    } catch (e: FtpException) {
        e.missing
    }

    private fun config(item: PayloadItem, on: Boolean): BootResult {
        // Not a name in UTF-8: the console knows the file by another one, which this app cannot write.
        if ('\uFFFD' in item.path) return BootResult.Failed
        val path = item.configPath
        // One character a byte, so that a line in any encoding goes back as it came; the item's own is written in UTF-8.
        fun raw(text: String) = String(text.toByteArray(), StandardCharsets.ISO_8859_1)
        fun text(list: ByteArray?) = list?.toString(StandardCharsets.ISO_8859_1).orEmpty()
        fun changed(text: String) = if (item.bootMechanism == AutoStart.LIST) {
            PayloadLayout.autoloadSet(text, raw(item.name), on)
        } else {
            PayloadLayout.pluginSet(text, raw(item.path), on)
        }
        val before = try {
            // Not there, with both of these: a change that was cut between its two renames. The new one takes the place.
            fetched(path) ?: run {
                if (listed(path + OLD) && listed(path + NEW)) transport.rename(path + NEW, path)
                fetched(path)
            }
        } catch (e: FtpException) {
            return BootResult.Failed
        }
        val wanted = changed(text(before))
        if (wanted == text(before)) return BootResult.Changed(on) // already as wanted
        val replaced = try {
            replace(path, before, wanted.toByteArray(StandardCharsets.ISO_8859_1))
            true
        } catch (e: FtpException) {
            false
        }
        // The list itself says it: only the last answer may have been lost, or another TV's upload was what got renamed.
        val there = runCatching { fetched(path)?.let { changed(text(it)) == text(it) } ?: false }.getOrDefault(replaced)
        return if (there) BootResult.Changed(on) else BootResult.Failed
    }

    /** Null when there is none; any other failure to read it must not pass for an empty one. */
    private fun fetched(path: String): ByteArray? = try {
        transport.fetch(path, maxConfigBytes)
    } catch (e: FtpException) {
        if (e.missing) null else throw e
    }

    private fun listed(path: String): Boolean = try {
        transport.list(path.substringBeforeLast('/')).any { it.name == path.substringAfterLast('/') }
    } catch (e: FtpException) {
        if (e.missing) false else throw e
    }

    /**
     * Puts [text] in the place of [was] (null: no file) whole, or leaves that: uploaded beside it, read back, renamed over
     * it, as [NovaConfig] does. What is set aside for a server that does not rename over a file is only ever put back here,
     * never read later: it has the lines the person took out.
     * shortcut: two TVs that change the same list in the same second use the same name beside it, and one change may be lost
     * ([config] then says that it failed, unless the two uploads overlapped); where the server does not rename over a file,
     * the whole list too. FTP has no lock.
     */
    private fun replace(path: String, was: ByteArray?, text: ByteArray) {
        val part = path + NEW
        val aside = path + OLD
        if (listed(aside)) transport.delete(aside) // so that, found beside a [part], it is always of that same change
        try {
            transport.store(part, text)
            if (!fetched(part).contentEquals(text)) throw FtpException("the upload did not read back as it was sent", final = true)
            if (!fetched(path).contentEquals(was)) throw FtpException("it is no longer what was read before", final = true)
            try {
                return transport.rename(part, path)
            } catch (e: FtpException) {
                if (!e.final || was == null) throw e
            }
        } catch (e: FtpException) {
            runCatching { transport.delete(part) }
            throw e
        }
        try {
            transport.rename(path, aside)
            transport.rename(part, path)
        } catch (e: FtpException) {
            runCatching { transport.rename(aside, path) }
            if (fetched(path) != null) runCatching { transport.delete(part) } // else both stay, for the next change to finish
            throw e
        }
        runCatching { transport.delete(aside) }
    }

    private companion object {
        const val MARKER_SUFFIX = ".auto_start"
        const val NEW = ".orbislink-new"
        const val OLD = ".orbislink-old"
    }
}
