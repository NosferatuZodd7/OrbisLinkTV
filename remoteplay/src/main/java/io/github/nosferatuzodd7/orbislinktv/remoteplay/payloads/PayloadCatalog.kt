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
    /** Can be sent to a loader port to run now. */
    val sendable: Boolean,
    /** The loader port a run would go to. */
    val port: Int,
    /** A file the jailbreak itself depends on: warn hard before touching it. */
    val critical: Boolean,
    /** How this folder makes a file start at boot (NONE = it cannot). */
    val bootMechanism: AutoStart,
    /** The text file that records the boot choice (LIST, INI); "" otherwise. */
    val configPath: String,
    /** Whether it starts at boot now. */
    val onBoot: Boolean,
)

/**
 * [items] across every readable folder of the console's kind; [unreachableFolders] are folder ids whose listing failed,
 * [searchedFolders] the paths looked in, and [missingFolders] those of them that do not exist on the console.
 */
data class Catalog(
    val items: List<PayloadItem>,
    val unreachableFolders: List<String>,
    val searchedFolders: List<String> = emptyList(),
    val missingFolders: List<String> = emptyList(),
)

/**
 * Lists the payloads already on a console (catalog decision 5(a): nothing is downloaded, no outside source). For each
 * fixed folder of the console's kind it lists the files, reads any boot-config file once, and works out each file's
 * current boot state with [PayloadLayout]'s ported rules. A folder whose listing fails (absent, server refuses) is
 * reported in [Catalog.unreachableFolders] rather than failing the whole scan.
 */
object PayloadCatalog {
    fun load(kind: Kind, transport: PayloadTransport, maxConfigBytes: Int = 1 shl 20): Catalog {
        val items = mutableListOf<PayloadItem>()
        val unreachable = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for (folder in PayloadLayout.folders(kind)) {
            val top = try {
                transport.list(folder.path)
            } catch (e: FtpException) {
                if (e.missing) missing.add(folder.path) else unreachable.add(folder.id)
                continue
            }
            // PLDMGR keeps each payload in its own sub-folder, a level down; everything else is flat.
            val files = if (folder.nested) {
                top.filter { it.isDirectory }.flatMap { sub ->
                    runCatching { transport.list(sub.path) }.getOrDefault(emptyList())
                }
            } else {
                top
            }

            val markers = files.filter { !it.isDirectory && it.name.endsWith(MARKER_SUFFIX) }.map { it.name }.toSet()
            val config = if (folder.configPath.isNotEmpty() &&
                (folder.autoStart == AutoStart.LIST || folder.autoStart == AutoStart.INI)
            ) {
                runCatching { transport.fetch(folder.configPath, maxConfigBytes).toString(StandardCharsets.UTF_8) }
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
                    AutoStart.LIST -> PayloadLayout.autoloadListed(config, entry.name)
                    AutoStart.INI -> PayloadLayout.pluginEnabled(config, entry.path)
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
                        sendable = PayloadLayout.sendable(kind, entry.name),
                        port = PayloadLayout.loaderPort(kind, entry.name),
                        critical = folder.criticalFile.isNotEmpty() && entry.name == folder.criticalFile,
                        bootMechanism = folder.autoStart,
                        configPath = folder.configPath,
                        onBoot = onBoot,
                    ),
                )
            }
        }
        return Catalog(items.sortedBy { it.name.lowercase() }, unreachable, PayloadLayout.folders(kind).map { it.path }, missing)
    }

    private const val MARKER_SUFFIX = ".auto_start"
}
