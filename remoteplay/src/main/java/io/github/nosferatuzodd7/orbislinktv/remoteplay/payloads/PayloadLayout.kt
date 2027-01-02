// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

/**
 * Where the homebrew enablers keep their payloads and plugins on the console, which loader port takes a file, and how
 * each folder marks the ones that start by themselves. A straight port of OrbisLink's `payload_layout` (C++): the TV
 * reuses the PC's rules and tables so a console behaves the same from either. Pure; no I/O. Catalog decision 5(a): the
 * TV only lists what is already on the console, downloads nothing.
 */
object PayloadLayout {
    enum class Kind { PS4, PS5 }

    /** How a folder marks the files that start by themselves. */
    enum class AutoStart {
        NONE,
        MARKER, // "<name>.auto_start" next to the file (etaHEN, OnionHEN)
        LIST, // listed in a text file (the PS5 autoloader's autoload.txt)
        INI, // "[default]" of GoldHEN's plugins.ini
    }

    data class Folder(
        val id: String,
        val path: String,
        /** The files it is about, lower case with the dot (".elf"). */
        val extensions: List<String>,
        val autoStart: AutoStart = AutoStart.NONE,
        /** The text file that decides it (LIST, INI). */
        val configPath: String = "",
        /** A file in it the jailbreak itself depends on. */
        val criticalFile: String = "",
        /** The files sit one level down, a folder each, or that under each of [PAYLOAD_MANAGER_SLOTS] (PLDMGR). */
        val nested: Boolean = false,
    )

    fun folders(kind: Kind): List<Folder> = when (kind) {
        Kind.PS4 -> listOf(
            Folder(NEXHEN_PAYLOADS, "/data/nexHEN/payloads", listOf(".elf", ".bin")),
            Folder("goldhen-payloads", "/data/GoldHEN/payloads", listOf(".bin"), AutoStart.NONE, criticalFile = "goldhen.bin"),
            Folder("payload-library", "/data/payloads", listOf(".bin", ".elf")),
            Folder("goldhen-plugins", "/data/GoldHEN/plugins", listOf(".prx"), AutoStart.INI, "/data/GoldHEN/plugins.ini"),
        )
        Kind.PS5 -> listOf(
            Folder(NEXHEN_PAYLOADS, "/data/nexHEN/payloads", listOf(".elf", ".self")),
            Folder("nexhen-plugins", "/data/nexHEN/plugins", listOf(".prx", ".sprx", ".elf", ".self")), // its toolbox says which load
            Folder("etahen-payloads", "/data/etaHEN/payloads", listOf(".elf", ".bin"), AutoStart.MARKER),
            Folder("etahen-plugins", "/data/etaHEN/plugins", listOf(".plugin", ".elf"), AutoStart.MARKER),
            Folder("onionhen-payloads", "/data/OnionHEN/payloads", listOf(".elf"), AutoStart.MARKER),
            Folder(ONIONHEN_PLUGINS, "/data/OnionHEN/plugins", listOf(".elf"), AutoStart.MARKER),
            Folder("autoloader", "/data/ps5_autoloader", listOf(".elf", ".bin", ".lua", ".js", ".jar"), AutoStart.LIST, "/data/ps5_autoloader/autoload.txt"),
            Folder(PAYLOAD_MANAGER, "/data/pldmgr/payloads", listOf(".elf", ".bin"), AutoStart.LIST, "/data/pldmgr/autoload.txt", nested = true),
        )
    }

    /** The enabler a folder is of, by its [Folder.id]; null for one that is nobody's. */
    fun owner(folderId: String): Activator? = Activator.entries.firstOrNull { folderId.startsWith("${it.label.lowercase()}-") }

    const val PAYLOAD_MANAGER = "pldmgr"

    /** OnionHEN's guide: it starts every plugin in this folder, marked or not. */
    const val ONIONHEN_PLUGINS = "onionhen-plugins"

    /** Where newer versions of Payload Manager keep each payload's folder; then what starts at boot is changed only on its own page. */
    val PAYLOAD_MANAGER_SLOTS = setOf("repo", "local")

    /** The homebrew enabler whose loaders the console has, read off the folders it keeps (see [activator]). */
    enum class Activator(val label: String) { NEXHEN("nexHEN"), GOLDHEN("GoldHEN"), ETAHEN("etaHEN"), ONIONHEN("OnionHEN"), UNKNOWN("") }

    /**
     * The activator: [hen], the enabler that answers ([UnlockDetect.detect]). When that is none of them, from the ids
     * of the [folders] that exist on the console: nexHEN wins when its folder is there, even next to a GoldHEN or etaHEN
     * folder, as its rules are the strictest (never an ELF to 9090); OnionHEN's comes last, so one it left behind changes
     * nothing for the others.
     */
    fun activator(kind: Kind, existingFolderIds: Set<String>, hen: String? = null): Activator = when {
        hen in UnlockDetect.HENS -> Activator.entries.first { it.label == hen }
        NEXHEN_PAYLOADS in existingFolderIds -> Activator.NEXHEN
        kind == Kind.PS4 && existingFolderIds.any { it.startsWith("goldhen-") } -> Activator.GOLDHEN
        kind == Kind.PS5 && existingFolderIds.any { it.startsWith("etahen-") } -> Activator.ETAHEN
        kind == Kind.PS5 && existingFolderIds.any { it.startsWith("onionhen-") } -> Activator.ONIONHEN
        else -> Activator.UNKNOWN
    }

    /**
     * The loader port that takes this file now, or null when no loader of [activator] takes it (the menu then offers no
     * Run). nexHEN: ELF loader 9021, for .self too on a PS5; its BIN loader 9090 is PS4-only (on a PS5, 9090 is its package
     * server, so nothing goes there). GoldHEN: its BinLoader 9090 takes .bin and .elf. etaHEN, or a PS5 whose activator is not known: ELF
     * 9021, .bin 9020, .lua 9026, .jar 9025, .js 50000. OnionHEN: the same without .bin, as its 9020 answers only the console itself. A PS4 whose activator is not known: only ELF, to 9021, since 9090
     * may not be a loader there.
     */
    fun loaderPort(kind: Kind, activator: Activator, fileName: String): Int? {
        val ext = lowerExtension(fileName)
        return when {
            activator == Activator.NEXHEN -> when (ext) {
                ".elf" -> 9021
                ".self" -> if (kind == Kind.PS5) 9021 else null
                ".bin" -> if (kind == Kind.PS4) 9090 else null
                else -> null
            }
            kind == Kind.PS4 && activator == Activator.GOLDHEN -> if (ext == ".bin" || ext == ".elf") 9090 else null
            kind == Kind.PS4 -> if (ext == ".elf") 9021 else null
            else -> when (ext) {
                ".elf", ".self" -> 9021
                ".bin" -> if (activator == Activator.ONIONHEN) null else 9020
                ".lua" -> 9026
                ".jar" -> 9025
                ".js" -> 50000
                else -> null
            }
        }
    }

    private const val NEXHEN_PAYLOADS = "nexhen-payloads"

    fun lowerExtension(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0) return ""
        return fileName.substring(dot).lowercase()
    }

    private val PAYLOAD_EXTENSIONS = listOf(".elf", ".bin", ".self", ".prx", ".sprx", ".plugin", ".lua", ".jar", ".js", ".so")
    // A version at the end after "-", "_", " " or ".": "-2.5b", "_v1.10", " 1.0" — a "v" or a dot in it, so "_30_fps" stays.
    // No \d and \s in these two, nor lowercase() below: on Android they take the digits, spaces and letters of every alphabet.
    private val VERSION = Regex("""^(.*?[^ ])[-_ .](v[0-9]+(\.[0-9]+)*[a-z]*[0-9]*(\.[0-9]+)*|[0-9]+(\.[0-9]+)+[a-z]*[0-9]*(\.[0-9]+)*)$""")

    private val TAG = Regex("^[-_]v?[0-9]+\\.[0-9]")

    // What a copy gets, from a browser or from the PC app ("x (2)"), from Windows ("x - Copy") or from Linux ("x (copy)"); macOS writes an accent apart.
    private const val COPY_WORD = "(copy|copia|c(\u00F3|\u00D3|o\u0301)pia)"
    private val COPY = Regex("^(.*[^ ])( *\\(([0-9]+|$COPY_WORD)\\)| - $COPY_WORD)$")

    /**
     * A payload's name whatever its version, its type and the mark of a copy, in any order: "kstuff-lite_v1.10.elf" -> "kstuff-lite",
     * "GoldHEN_v2.4b18 (1).bin" -> "goldhen". The PC app has the same rule: payload_names.tsv says it in words.
     */
    fun payloadKey(fileName: String): String {
        var key = fileName.map { if (it in 'A'..'Z') it + 32 else it }.joinToString("")
        do {
            val before = key
            key = stripExtensions(key)
            key = (COPY.matchEntire(key) ?: VERSION.matchEntire(key))?.groupValues?.get(1) ?: key
        } while (key != before)
        return key
    }

    /** The version read off a file name, or "" when it has none: "GoldHEN_v2.4b18.bin" -> "v2.4b18", "ps4debug.bin" -> "". */
    fun payloadVersion(fileName: String): String {
        val key = stripExtensions(fileName.lowercase())
        return VERSION.matchEntire(key)?.groupValues?.get(2) ?: ""
    }

    private fun stripExtensions(nameLower: String): String {
        var key = nameLower
        var again = true
        while (again) {
            again = false
            for (e in PAYLOAD_EXTENSIONS) if (key.length > e.length && key.endsWith(e)) {
                key = key.substring(0, key.length - e.length)
                again = true
            }
        }
        return key
    }

    /** What is known of a payload people keep on a console (found by [payloadKey]); the English text is from the authors' own pages. */
    data class KnownPayload(val keys: String, val text: String, val source: String)

    /** The entry for this file, or null. The whole name must match a key: "kstuff-lite" is not "kstuff". */
    fun knownPayload(fileName: String): KnownPayload? {
        val key = payloadKey(fileName)
        if (key.isEmpty()) return null
        // A tag with words after its number ("kstuff-ng_v1.06-beta") is no version to payloadKey: the longest name before one.
        return KNOWN.flatMap { entry -> entry.keys.split('|').map { it to entry } }
            .filter { (name, _) -> key == name || key.startsWith(name) && TAG.containsMatchIn(key.substring(name.length)) }
            .maxByOrNull { (name, _) -> name.length }?.second
    }

    // ── autoload.txt (PS5 autoloader) ───────────────────────────────────────────

    /** The file names it starts, in order (comments and "!<ms>" waits dropped). */
    fun autoloadEntries(text: String): List<String> =
        splitLines(text).lines.filter { !isComment(it) && !isDelay(it) }.map { it.trimBlanks() }

    fun autoloadListed(text: String, name: String): Boolean = autoloadEntries(text).contains(name)

    /** Adds the name at the end, or takes it out together with the "!<ms>" wait right before it. */
    fun autoloadSet(text: String, name: String, listed: Boolean): String {
        val lines = splitLines(text)
        if (listed) {
            if (autoloadListed(text, name)) return text
            val items = lines.lines.toMutableList()
            while (items.isNotEmpty() && items.last().trimBlanks().isEmpty()) items.removeAt(items.size - 1)
            items.add(name)
            return joinLines(items, lines.crlf)
        }
        val kept = mutableListOf<String>()
        for (line in lines.lines) {
            if (!isComment(line) && !isDelay(line) && line.trimBlanks() == name) {
                if (kept.isNotEmpty() && isDelay(kept.last())) kept.removeAt(kept.size - 1)
                continue
            }
            kept.add(line)
        }
        return if (kept.size == lines.lines.size) text else joinLines(kept, lines.crlf)
    }

    // ── plugins.ini (GoldHEN) ────────────────────────────────────────────────────

    /** Whether the plugin at [path] loads for every game ("[default]"). */
    fun pluginEnabled(ini: String, path: String): Boolean {
        var section = ""
        for (line in splitLines(ini).lines) {
            val header = sectionHeader(line)
            if (header != null) { section = header; continue }
            val plugin = parsePluginLine(line)
            if (section == "default" && plugin != null && plugin.first == path) {
                val v = plugin.second
                return v.isEmpty() || v == "true" || v == "1"
            }
        }
        return false
    }

    /** Turns the plugin on or off in "[default]" (made when missing); other sections are left as they are. */
    fun pluginSet(ini: String, path: String, enabled: Boolean): String {
        val lines = splitLines(ini).lines.toMutableList()
        val crlf = splitLines(ini).crlf
        val wanted = path + if (enabled) "=true" else "=false"
        var section = ""
        var defaultStart = -1
        var defaultEnd = -1 // one past its last non-blank line
        for (i in lines.indices) {
            val header = sectionHeader(lines[i])
            if (header != null) {
                section = header
                if (header == "default") { defaultStart = i + 1; defaultEnd = i + 1 }
                continue
            }
            if (section != "default") continue
            if (lines[i].trimBlanks().isNotEmpty()) defaultEnd = i + 1
            val plugin = parsePluginLine(lines[i])
            if (plugin != null && plugin.first == path) {
                if (lines[i].trimBlanks() == wanted) return ini
                lines[i] = wanted
                return joinLines(lines, crlf)
            }
        }
        if (!enabled) return ini
        if (defaultStart < 0) {
            val head = mutableListOf("[default]", wanted)
            if (lines.isNotEmpty()) head.add("")
            lines.addAll(0, head)
        } else {
            lines.add(defaultEnd, wanted)
        }
        return joinLines(lines, crlf)
    }

    // ── text helpers (ported from payload_layout.cpp) ────────────────────────────

    private class Lines(val lines: List<String>, val crlf: Boolean)

    private fun splitLines(text: String): Lines {
        val crlf = text.contains("\r\n")
        val out = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = text.indexOf('\n', start)
            if (end == -1) end = text.length
            var line = text.substring(start, end)
            if (line.isNotEmpty() && line.last() == '\r') line = line.dropLast(1)
            out.add(line)
            start = end + 1
        }
        return Lines(out, crlf)
    }

    private fun joinLines(lines: List<String>, crlf: Boolean): String {
        val eol = if (crlf) "\r\n" else "\n"
        return buildString { for (line in lines) { append(line); append(eol) } }
    }

    /** Without the blanks of ASCII around it: the text has one character a byte, and trim() takes the byte A0 for a blank too. */
    private fun String.trimBlanks() = trim { it <= ' ' }

    private fun isDelay(line: String): Boolean {
        val t = line.trimBlanks()
        return t.length >= 2 && t[0] == '!' && t.drop(1).all { it.isDigit() }
    }

    private fun isComment(line: String): Boolean {
        val t = line.trimBlanks()
        return t.isEmpty() || t[0] == '#' || t[0] == ';'
    }

    /** A plugins.ini line: path and its value ("" when the line has none, which older GoldHEN reads as on). */
    private fun parsePluginLine(line: String): Pair<String, String>? {
        val t = line.trimBlanks()
        if (t.isEmpty() || t[0] == ';' || t[0] == '#' || t[0] == '[') return null
        val eq = t.lastIndexOf('=')
        return if (eq == -1) t to "" else {
            val p = t.substring(0, eq).trimBlanks()
            if (p.isEmpty()) null else p to t.substring(eq + 1).trimBlanks().lowercase()
        }
    }

    private fun sectionHeader(line: String): String? {
        val t = line.trimBlanks()
        if (t.length < 2 || t.first() != '[' || t.last() != ']') return null
        return t.substring(1, t.length - 1).trimBlanks()
    }

    // GoldHEN's own plugins, then the payloads people keep on a PS4 and a PS5. English, from the projects' pages; a
    // source is the project's page, never a download address. Ported from payload_layout.cpp (Jan 2027).
    // Public for the app's PayloadQrTest and scripts/make-payload-qrs.py: each source has a QR made at build time.
    val KNOWN = listOf(
        KnownPayload("afr", "Redirects a game's files to /data/, for mods (Application File Redirector).", ""),
        KnownPayload("button_swap", "Swaps the X and O buttons, as on consoles of Asian regions.", ""),
        KnownPayload("force_1080p_display", "Tells games the console is connected to a 1080p display.", ""),
        KnownPayload("force_30_fps", "Makes any game run at 30 FPS.", ""),
        KnownPayload("fliprate_remover", "Removes the frame-rate limit of games that set it with sceVideoOutSetFlipRate.", ""),
        KnownPayload("frame_logger", "Logs frame-time statistics.", ""),
        KnownPayload("gamepad_helper", "Dead zones, touchpad button, button mapping and vibration strength of your own.", ""),
        KnownPayload("game_patch", "Applies GoldHEN's game patches (/data/GoldHEN/patches) before a game starts.", ""),
        KnownPayload("no_share_watermark", "Removes the watermark, and the video and screenshot blocks, of games.", ""),
        KnownPayload("goldhen", "GoldHEN itself: the PS4's homebrew enabler, loaded again at every boot.", ""),
        KnownPayload("ps4debug", "A debugger for PS4 cheat and trainer tools (PS4 Cheater, Reaper…).", ""),
        KnownPayload("ftp|ftp-server|ftps4|ftpsrv", "An FTP server on the console, to reach its files from a PC.", ""),
        KnownPayload("app2usb", "Moves installed games to a USB drive, linked back so they still start.", ""),
        KnownPayload("app-dumper|app_dumper|dumper|ps5-app-dumper", "Copies installed games out of the console (to a USB drive).", ""),
        KnownPayload("backup|db-backup", "Backs up the console's system databases to a USB drive.", ""),
        KnownPayload("restore|db-restore", "Puts back the system databases a backup payload saved.", ""),
        KnownPayload("disable-updates|disable_updates|block-updates", "Stops the console from downloading system updates.", ""),
        KnownPayload("enable-updates|enable_updates", "Lets the console download system updates again.", ""),
        KnownPayload("history-blocker|history_blocker", "Stops the web browser from keeping its history.", ""),
        KnownPayload("kernel-dumper|kernel_dumper", "Copies the console's kernel to a USB drive.", ""),
        KnownPayload("module-dumper|module_dumper", "Copies the system's modules to a USB drive.", ""),
        KnownPayload("fan-threshold|fan_threshold|fan threshold|fan-control", "Sets the temperature at which the fan speeds up.", ""),
        KnownPayload("todex", "Makes the console report itself as a test kit (DEX).", ""),
        KnownPayload("mira", "Mira: an older homebrew enabler, with plugins of its own.", ""),
        KnownPayload("hen|vtx-hen", "HEN: an older homebrew enabler.", ""),
        KnownPayload("disable-aslr|disable_aslr", "Turns off address space randomisation, for debugging.", ""),
        KnownPayload("exit-idu|exit_idu", "Takes the console out of its demo (kiosk) mode.", ""),
        KnownPayload(
            "etahen",
            "etaHEN: a PS5 homebrew enabler (FTP, the package installer, cheats, plugins). 3.0 Beta is for firmware 14.00 to 14.42: " +
                "on 13.60 and older, its author says to stay on 2.5B.",
            "https://github.com/etaHEN/etaHEN",
        ),
        KnownPayload("kstuff|kstuff-lite", "Kernel patches that let fake packages (fPKG) run, and turn on the debug settings.", ""),
        KnownPayload(
            "kstuff-ng|kstuff_ng",
            "kstuff-ng: kernel patches that let fake packages (fPKG) run on a PS5. Its version 1.06 is for firmware up to 13.60, " +
                "with a separate file for 14.x (kstuff-14xx). Never run two kstuffs at the same time.",
            "",
        ),
        KnownPayload(
            "kstuff-14xx",
            "kstuff-ng's file only for firmware 14.00 to 14.42. Only nexHEN 1.50 and older needs it there; never run it with another kstuff.",
            "",
        ),
        KnownPayload(
            "kstuff-ng-p2k",
            "Pharaoh2k's build of kstuff-ng: one file for firmware 1.00 to 14.42. Never run two kstuffs at the same time.",
            "",
        ),
        KnownPayload(
            "nexhen|nexhen-ps4|nexhen-ps5|nexhen_ps5",
            "nexHEN: a homebrew enabler for the PS4 and PS5 (FTP, the package installer, cheats, plugins), with a kstuff inside. " +
                "Only version 1.50 and older, on firmware 14.00 to 14.42, need kstuff-14xx too: from 2.00 on it has the one for that firmware.",
            "",
        ),
        KnownPayload(
            "pldmgr|payload-manager|payload_manager|payloadmanager",
            "Payload Manager: keeps payloads on the PS5 and starts them, from its own page on port 8084 of the console.",
            "",
        ),
        KnownPayload(
            "kraken-mount|kraken_mount|krakenmount",
            "Kraken Mount: mounts game images on a PS5. Not to be loaded together with TITAN-CORE or ShadowMountPlus.",
            "",
        ),
        KnownPayload("elfldr|elf-loader|elfloader", "The ELF loader: it takes payloads on port 9021.", ""),
        KnownPayload("shadowmountplus|shadowmount", "Mounts game images, and puts homebrew app folders on the home screen.", ""),
        KnownPayload("ps5debug", "A debugger for PS5 cheat tools.", ""),
        KnownPayload("klogsrv|klog", "Sends the kernel's log over the network.", "https://github.com/ps5-payload-dev/klogsrv"),
        // A jailbreak: named only, never linked or explained (project rule).
        KnownPayload("byepervisor", "Byepervisor: a hypervisor jailbreak. OrbisLink TV does not provide or link to jailbreaks.", ""),
        KnownPayload(
            "titan-core|titan core|titan_core",
            "Starts installed PS5 fake packages on firmware up to 13.60, with kstuff-lite and ShadowMountPlus inside: " +
                "load it alone, not with them or Kraken Mount. Experimental.",
            "https://github.com/devchmod/TITAN-CORE",
        ),
        KnownPayload("gdbsrv", "A GDB debugging server on the console.", ""),
        // Account activators: named and described only, never linked; the app's page says what each changes before it runs.
        KnownPayload("offact", "Activates a PSN account on the console offline.", ""),
        KnownPayload(
            "aio-activator|ps5-account-activator",
            "An account activator: writes an Account ID and a fake PSN sign-in for the console's current user. Not needed " +
                "when the account is already activated.",
            "",
        ),
        KnownPayload(
            "np-fake-signin",
            "Writes a fake PSN sign-in for the console's current user. Not needed when the account is already activated.",
            "",
        ),
        KnownPayload(
            "ps5debug-ng|ps5debug_ng",
            "ps5debug-NG: a debugger for PS5 cheat tools that works with ps5debug's clients (port 744). Its authors list " +
                "firmware 3.00 to 14.42.",
            "https://github.com/Pharaoh2k/ps5debug-NG",
        ),
        KnownPayload(
            "onionhen",
            "OnionHEN: a PS5 homebrew enabler with a Toolbox in the settings (payloads, plugins, cheats). Load your own " +
                "kstuff first. Its author lists firmware 4.03 to 14.42.",
            "https://github.com/aydencharles/onionHEN",
        ),
        // Carries the hypervisor jailbreak and fakelibs: named only, never linked or explained (project rule).
        KnownPayload("hyperhen", "HyperHEN: a PS5 homebrew enabler built on OnionHEN.", ""),
        // A jailbreak: named only, never linked or explained (project rule).
        KnownPayload(
            "relapse|relapse-exploit",
            "Relapse: a PS5 jailbreak. OrbisLink TV does not provide or link to jailbreaks.",
            "",
        ),
    )
}
