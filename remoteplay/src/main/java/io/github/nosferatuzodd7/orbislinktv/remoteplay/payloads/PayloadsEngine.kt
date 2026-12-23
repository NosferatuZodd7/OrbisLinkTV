// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Kind
import java.nio.charset.StandardCharsets

/** Why running a payload could not be done. */
enum class RunFailure {
    /** The loader this file needs is not answering on the console: not supported on this payload/activator. */
    NOT_SUPPORTED,

    /** The file could not be read from the console (gone, or larger than the limit). */
    FETCH,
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
    private val transport: PayloadTransport,
    private val loader: LoaderSender,
    /** A payload must be no bigger than this to be sent (they are small; this stops a huge file eating memory). */
    private val maxExecuteBytes: Int = 16 shl 20,
    private val maxConfigBytes: Int = 1 shl 20,
) {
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
        // A loader port that does not answer is "not supported on this payload/activator", not a silent failure.
        return if (loader.send(host, port, bytes).sent) ExecuteResult.Sent
        else ExecuteResult.Failed(RunFailure.NOT_SUPPORTED)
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
        val before = try {
            transport.fetch(item.configPath, maxConfigBytes)
        } catch (e: FtpException) {
            // A missing config file is an empty one to start from; any other failure to read it must not clobber it.
            if (e.missing) null else return BootResult.Failed
        }
        val text = before?.toString(StandardCharsets.UTF_8).orEmpty()
        val changed = if (item.bootMechanism == AutoStart.LIST) {
            PayloadLayout.autoloadSet(text, item.name, on)
        } else {
            PayloadLayout.pluginSet(text, item.path, on)
        }
        if (changed == text) return BootResult.Changed(on) // already as wanted
        return try {
            transport.store(item.configPath, changed.toByteArray(StandardCharsets.UTF_8))
            BootResult.Changed(on)
        } catch (e: FtpException) {
            // What is there now may be a part of the list, and the console would start only that part.
            runCatching { if (before == null) transport.delete(item.configPath) else transport.store(item.configPath, before) }
            BootResult.Failed
        }
    }

    private companion object {
        const val MARKER_SUFFIX = ".auto_start"
    }
}
