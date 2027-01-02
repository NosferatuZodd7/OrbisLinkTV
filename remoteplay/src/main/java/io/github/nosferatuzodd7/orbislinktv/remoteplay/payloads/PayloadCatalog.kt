// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Kind
import java.nio.charset.StandardCharsets

/** One payload already on the console, with everything the menu shows and needs to act on it. */
data class PayloadItem(
    val name: String,
    /** Absolute path on the console. */
    val path: String,
    val folderId: String,
    val size: Long,
    /** Read off the file name, or "". */
    val version: String,
    /** The author's own description, or "" when the payload is not in [PayloadLayout]'s table. */
    val description: String,
    /** The project's page, or "". */
    val source: String,
    /** The loader port a run goes to, or null when no loader of the console's activator takes this file. */
    val port: Int?,
    /** A file the jailbreak itself depends on: warn hard before touching it. */
    val critical: Boolean,
    /** How this folder makes a file start at boot (NONE = it cannot). */
    val bootMechanism: AutoStart,
    /** The text file that records the boot choice (LIST, INI); "" otherwise. */
    val configPath: String,
    /** Whether it starts at boot now. */
    val onBoot: Boolean,
    /** On a PS5 that runs another enabler, the one whose folder this is in: only that one starts it at boot. */
    val leftOf: String? = null,
) {
    /** Can be sent to a loader port to run now. */
    val sendable: Boolean get() = port != null
}

/**
 * [items] across every readable folder of the console's kind; [unreachableFolders] are folder ids whose listing failed,
 * [searchedFolders] the paths looked in, [missingFolders] those of them that do not exist on the console, and
 * [activator] the enabler whose loader rules set each item's port.
 */
data class Catalog(
    val items: List<PayloadItem>,
    val unreachableFolders: List<String>,
    val searchedFolders: List<String> = emptyList(),
    val missingFolders: List<String> = emptyList(),
    val activator: PayloadLayout.Activator = PayloadLayout.Activator.UNKNOWN,
)

/**
 * Lists the payloads already on a console (catalog decision 5(a): nothing is downloaded, no outside source). For each
 * fixed folder of the console's kind it lists the files, reads any boot-config file once, and works out each file's
 * current boot state with [PayloadLayout]'s ported rules. A folder whose listing fails (absent, server refuses) is
 * reported in [Catalog.unreachableFolders] rather than failing the whole scan. On a PS5 whose enabler is known ([sure]), its own folders' come first.
 */
object PayloadCatalog {
    fun load(kind: Kind, transport: PayloadTransport, maxConfigBytes: Int = 1 shl 20, hen: String? = null, sure: Boolean = true): Catalog {
        val items = mutableListOf<PayloadItem>()
        val unreachable = mutableListOf<String>()
        val missing = mutableListOf<String>()
        // Every folder is listed first: which of them exist may decide the activator, and so each file's loader port.
        var silent = false
        val listed = PayloadLayout.folders(kind).mapNotNull { folder ->
            try {
                if (silent) throw FtpException("the console says nothing", silent = true)
                folder to transport.list(folder.path)
            } catch (e: FtpException) {
                if (e.missing) missing.add(folder.path) else unreachable.add(folder.id)
                silent = e.silent
                null
            }
        }
        val activator = PayloadLayout.activator(kind, listed.map { it.first.id }.toSet(), hen)
        val running = activator.takeIf { kind == Kind.PS5 && sure && it.label == hen }
        fun inside(dir: FtpEntry) = runCatching { transport.list(dir.path) }.getOrDefault(emptyList())
        for ((from, top) in listed) {
            // PLDMGR keeps each payload in its own sub-folder, a level down, or two in its newer versions; everything else is flat.
            val (slots, others) = top.filter { from.nested && it.isDirectory }.partition { it.name in PayloadLayout.PAYLOAD_MANAGER_SLOTS }
            val slotted = slots.flatMap(::inside)
            val files = if (from.nested) slotted + (slotted.filter { it.isDirectory } + others).flatMap(::inside) else top
            val folder = if (slots.isEmpty()) from else from.copy(autoStart = AutoStart.NONE, configPath = "")

            val markers = files.filter { !it.isDirectory && it.name.endsWith(MARKER_SUFFIX) }.map { it.name }.toSet()
            val config = if (folder.configPath.isNotEmpty() &&
                (folder.autoStart == AutoStart.LIST || folder.autoStart == AutoStart.INI)
            ) {
                runCatching { transport.fetch(folder.configPath, maxConfigBytes).toString(StandardCharsets.ISO_8859_1) }
                    .getOrDefault("")
            } else {
                ""
            }

            for (entry in files) {
                if (entry.isDirectory || entry.name.endsWith(MARKER_SUFFIX) || entry.path == folder.configPath) continue
                if (PayloadLayout.lowerExtension(entry.name) !in folder.extensions) continue
                val onBoot = when (folder.autoStart) {
                    AutoStart.NONE -> false
                    AutoStart.MARKER -> markers.contains(entry.name + MARKER_SUFFIX)
                    AutoStart.LIST -> PayloadLayout.autoloadListed(config, raw(entry.name))
                    AutoStart.INI -> PayloadLayout.pluginEnabled(config, raw(entry.path))
                }
                val known = PayloadLayout.knownPayload(entry.name)
                items.add(
                    PayloadItem(
                        name = entry.name,
                        path = entry.path,
                        folderId = folder.id,
                        size = entry.size,
                        version = PayloadLayout.payloadVersion(entry.name),
                        description = known?.text ?: "",
                        source = known?.source ?: "",
                        port = PayloadLayout.loaderPort(kind, activator, entry.name),
                        critical = folder.criticalFile.isNotEmpty() && entry.name == folder.criticalFile,
                        bootMechanism = folder.autoStart,
                        configPath = folder.configPath,
                        onBoot = onBoot,
                        leftOf = PayloadLayout.owner(folder.id)?.takeIf { running != null && it != running }?.label,
                    ),
                )
            }
        }
        return Catalog(items.sortedWith(compareBy({ running != null && PayloadLayout.owner(it.folderId) != running }, { it.name.lowercase() })), unreachable, PayloadLayout.folders(kind).map { it.path }, missing, activator)
    }

    /** A name as a boot list has it, one character a byte: a line in any encoding is told, and goes back, as it came. */
    internal fun raw(text: String) = String(FtpClient.encoded(text), StandardCharsets.ISO_8859_1)

    private const val MARKER_SUFFIX = ".auto_start"
}
