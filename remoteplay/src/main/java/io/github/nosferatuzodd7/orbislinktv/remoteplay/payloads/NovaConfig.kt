// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.StringReader
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The only settings of NOVA this app touches, and it only ever turns them on: another app may be using them. */
enum class NovaSetting(internal val section: String, internal val key: String) {
    LanAccess("bridge", "lan_enabled"),
    DiskSpace("features", "disk_space"),
    Notices("features", "notify"),
}

enum class NovaConfigFailure {
    /** The console's FTP server does not answer. */
    NoAnswer,

    /** The file there is not one this app may merge into: left as it is. */
    Refused,

    /** Its other values are not the ones last saved, and nobody said yet which stay ([NovaConfigChoice]). Nothing was written. */
    Differs,

    /** Written each time, and each time another app, or NOVA, wrote its own over it. */
    NotKept,

    /** Reading, the backup or the change failed. */
    Failed,
}

/** NOVA's settings on the console are not the ones the apps last saved a copy of: which ones stay. */
enum class NovaConfigChoice { Ask, KeepThere, BringBack }

class NovaConfigException(val failure: NovaConfigFailure, message: String) : Exception(message)

/**
 * NOVA's settings on the console, as OrbisLink's `nova_setup.cpp` changes them. The file is never open for writing: the
 * new one is uploaded beside it under a name of [installation]'s own, read back, and renamed over it only while it still
 * holds what was merged into; the backup, one for every app, is made first and only from a whole file, so at every moment
 * one of the two is whole. What another app writes meanwhile is merged into, not undone, and a change counts as done only
 * once it is still there [SETTLE_MS] later (FTP has no lock: an app that stands still for longer can still undo it).
 * Blocking. [confirming] is called before each of those waits.
 */
class NovaConfig(
    private val files: ConsoleFiles,
    private val installation: String,
    /** For sure ([io.github.nosferatuzodd7.orbislinktv.remoteplay.RemotePlayRepository.isStill]). Blocking. */
    private val isStill: () -> Boolean = { true },
    private val confirming: () -> Unit = {},
    private val pause: (Long) -> Unit = Thread::sleep,
) {
    private val changes: PayloadTransport = SureChanges(files, isStill)

    /** Turns [settings] on, every other key kept; false when the console had them on already and nothing was written. */
    fun turnOn(settings: Set<NovaSetting>, choice: NovaConfigChoice = NovaConfigChoice.Ask): Boolean {
        if (settings.isEmpty()) return false
        var before = "" // the last whole file seen there
        var failure = NovaConfigFailure.Failed
        var why = ""
        var brought = false // the saved ones went in: what changes after that is not undone
        var settled = false
        var tries = 0
        while (true) {
            val current = try {
                read(PATH).let { now ->
                    // Another app may be halfway through it.
                    if (tries > 0 && now != null && cut(now)) { pause(SETTLE_MS); read(PATH) } else now
                }
            } catch (e: FtpException) {
                throw NovaConfigException(if (tries == 0 && !e.final) NovaConfigFailure.NoAnswer else NovaConfigFailure.Failed, "could not read it: ${e.message}")
            }
            // Missing or empty: a change that stopped halfway leaves it so, and a copy is then the file.
            val lost = current.isNullOrBlank() || (tries > 0 && cut(current))
            if (!lost) before = current else if (tries == 0) before = copy()
            val there = before // or what stands in for it: one set aside may be older than the backup, and then it is asked about too
            val saved = if (lost && tries > 0) null else try {
                read(BACKUP)
            } catch (e: FtpException) {
                throw NovaConfigException(NovaConfigFailure.Failed, "could not read its backup: ${e.message}")
            }
            val differs = saved != null && lacks(there, saved)
            // But what an app turned on since that copy stays on, the LAN access first: the copy is from before each change.
            if (differs && !brought && choice == NovaConfigChoice.BringBack) before = merge(saved, on(there))
            val merged = merge(before, settings)
            if (!lost && plain(parse(current)) == plain(parse(merged))) {
                if (tries == 0 || settled) return tries > 0 // a write whose answer was lost counts
                brought = true
                confirming()
                pause(SETTLE_MS)
                settled = true
                continue
            }
            if (differs && tries == 0 && choice == NovaConfigChoice.Ask) throw NovaConfigException(NovaConfigFailure.Differs, "it has not the values last saved")
            if (tries == 3) {
                if (lost && before.isNotEmpty()) quietly { write(PATH, before, was = current.orEmpty()) }
                throw NovaConfigException(failure, why)
            }
            // Only a whole file replaces the backup, and one that lost what the backup has, only when the user keeps it.
            if (if (differs) tries == 0 && choice == NovaConfigChoice.KeepThere else !lost && saved != current) try {
                write(BACKUP, there, was = null)
            } catch (e: FtpException) {
                throw NovaConfigException(NovaConfigFailure.Failed, "could not back it up: ${e.message}")
            }
            tries++
            settled = false
            try {
                write(PATH, merged, was = current.orEmpty())
                brought = true
                failure = NovaConfigFailure.NotKept
                why = "it did not keep what was sent"
            } catch (e: FtpException) {
                failure = NovaConfigFailure.Failed
                why = "could not write it: ${e.message}"
                pause(200) // a refusal of a moment
            }
        }
    }

    /** What a lost file is made from: one an app that stopped between two renames set aside, this one's first, then a backup. */
    private fun copy(): String = try {
        val aside = listed(PATH.substringBeforeLast('/')).filter { !it.isDirectory && it.name.matches(ASIDE) }
            .map { it.path }.sortedByDescending { it == aside(PATH) }
        (aside + BACKUP + TV_BACKUP).firstNotNullOfOrNull { path -> read(path)?.takeIf { parse(it) != null } }.orEmpty()
    } catch (e: FtpException) {
        throw NovaConfigException(NovaConfigFailure.Failed, "it is not there, and a copy of it could not be read: ${e.message}")
    }

    private fun aside(path: String) = "$path.orbislink-$installation-old"

    /** The whole text at [path]; null only when the console refuses it and does not list it either. */
    private fun read(path: String): String? {
        val bytes = try {
            files.fetch(path, MAX_BYTES)
        } catch (e: FtpException) {
            if (!e.final || listedSize(path) != null) throw e
            return null
        }
        // An empty file from a server without SIZE is believed only when it is listed as one.
        val size = files.size(path) ?: if (bytes.isEmpty()) listedSize(path) ?: 1 else bytes.size.toLong()
        if (size != bytes.size.toLong()) throw FtpException("it did not come whole", final = true)
        return try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            "not text" // so not JSON either
        }
    }

    /** Null when it is not listed. */
    private fun listedSize(path: String): Long? = listed(path.substringBeforeLast('/')).firstOrNull { it.name == path.substringAfterLast('/') }?.size

    /** A folder that does not list counts as not there only when the one above lists without it. */
    private fun listed(folder: String): List<FtpEntry> = try {
        files.listAll(folder)
    } catch (e: FtpException) {
        if (files.listAll(folder.substringBeforeLast('/')).any { it.name == folder.substringAfterLast('/') }) throw e
        emptyList()
    }

    /** Replaces [path] whole, or leaves it as it was; with [was], only while it still holds that text ("" for none). */
    private fun write(path: String, text: String, was: String?) {
        val part = "$path.orbislink-$installation-new"
        try {
            if (isStill()) quietly { files.makeDir(path.substringBeforeLast('/')) } // there already: fine
            changes.store(part, text.toByteArray())
            if (read(part) != text) throw FtpException("the upload did not read back as it was sent", final = true)
            if (was != null && read(path).orEmpty() != was) throw FtpException("it is no longer what was read before", final = true)
            replace(part, path)
        } catch (e: FtpException) {
            quietly { changes.delete(part) }
            throw e
        }
    }

    private fun replace(part: String, path: String) {
        try {
            return changes.rename(part, path)
        } catch (e: FtpException) {
            if (!e.final) throw e
        }
        // Refused: perhaps over a file that is there. That one aside, then.
        val aside = aside(path)
        quietly { changes.delete(aside) } // one that a run that stopped here left in the way
        changes.rename(path, aside)
        try {
            changes.rename(part, path)
        } catch (e: FtpException) {
            quietly { changes.rename(aside, path) }
            throw e
        }
        quietly { changes.delete(aside) }
    }

    private fun quietly(step: () -> Unit) {
        try {
            step()
        } catch (_: FtpException) {
        }
    }

    companion object {
        const val PATH = "/data/nova/config.json"

        /** One, whichever app makes it. */
        internal const val BACKUP = "$PATH.orbislink-backup"

        /** The one OrbisLink TV made of its own until 0.1.2. */
        internal const val TV_BACKUP = "$PATH.orbislink-tv-backup"
        internal const val SETTLE_MS = 5_000L

        /** What an app of ours set aside: this one's or another device's (the PC numbers its later ones), or an earlier version's. Not the backup's own. */
        private val ASIDE = Regex("config\\.json\\.orbislink-(tv-|[0-9a-f]{8}-(\\d+-)?)?old")
        private const val MAX_BYTES = 256 * 1024
        private const val MAX_DEPTH = 32

        /** [current] ("" for no file) with [settings] on and everything else as it was, checked by reading it back. */
        internal fun merge(current: String, settings: Set<NovaSetting>): String {
            fun refuse(why: String): Nothing = throw NovaConfigException(NovaConfigFailure.Refused, why)
            val config = if (current.isBlank()) JSONObject().put("schema_version", 2) else parse(current) ?: refuse("it is not a JSON object")
            // Schema 1 is migrated by NOVA itself: a key added here would be lost in that.
            if (config.opt("schema_version") != 2) refuse("it is not schema 2")
            val expected = plain(config).toMutableMap()
            for (setting in settings) {
                if (!config.has(setting.section)) config.put(setting.section, JSONObject())
                val section = config.optJSONObject(setting.section) ?: refuse("its \"${setting.section}\" is not an object")
                section.put(setting.key, true)
                expected[setting.section] = (expected[setting.section] as? Map<*, *>).orEmpty() + (setting.key to true)
            }
            val merged = config.toString(2) + "\n"
            if (plain(parse(merged)) != expected) refuse("the change would touch more than what was asked")
            return merged
        }

        /**
         * Whether a value of [saved], but for those the apps themselves set, is another in [now], or missing: NOVA writes its
         * defaults over a file it cannot read, with every key. False when either is not an object, and nothing can be said.
         */
        internal fun lacks(now: String, saved: String): Boolean {
            val there = parse(now) ?: return false
            val kept = parse(saved) ?: return false
            fun lacks(now: Any?, saved: Any?, at: String): Boolean = when {
                NovaSetting.entries.any { at == "/${it.section}/${it.key}" } -> false
                saved is Map<*, *> && saved.isNotEmpty() -> saved.any { (key, value) -> lacks((now as? Map<*, *>)?.get(key), value, "$at/$key") }
                saved is List<*> && saved.isNotEmpty() -> saved.withIndex().any { (i, value) -> lacks((now as? List<*>)?.getOrNull(i), value, "$at/$i") }
                else -> now != saved // JSON's own null is an object here, so a missing one is never equal to it
            }
            return lacks(plain(there), plain(kept), "")
        }

        private fun on(text: String): Set<NovaSetting> =
            parse(text).let { now -> NovaSetting.entries.filterTo(mutableSetOf()) { now?.optJSONObject(it.section)?.opt(it.key) == true } }

        /** Null for anything but a JSON object to the letter: org.json alone takes comments, 0x10 and text after the end. */
        private fun parse(text: String): JSONObject? = try {
            // A lone surrogate ("\ud800") has no UTF-8 to be written back in, and NOVA's own parser refuses it.
            if (strict(text)) JSONObject(text).takeIf { json -> json.toString().let { it.toByteArray().decodeToString() == it } } else null
        } catch (_: JSONException) {
            null
        }

        /** Ends before its end, or is no JSON at all, as half an upload; not one that is whole and that only this app cannot write back. */
        private fun cut(text: String): Boolean = try {
            JsonReader(StringReader(text)).run { skipValue(); peek() != JsonToken.END_DOCUMENT }
        } catch (_: IOException) {
            true
        } catch (_: NumberFormatException) {
            false
        }

        private fun strict(text: String): Boolean {
            val reader = JsonReader(StringReader(text))
            var depth = 0
            try {
                while (true) {
                    when (reader.peek()) {
                        JsonToken.BEGIN_OBJECT -> { reader.beginObject(); depth++ }
                        JsonToken.BEGIN_ARRAY -> { reader.beginArray(); depth++ }
                        JsonToken.END_OBJECT -> { reader.endObject(); depth-- }
                        JsonToken.END_ARRAY -> { reader.endArray(); depth-- }
                        JsonToken.NAME -> reader.nextName()
                        // One that no Double holds (1e999) cannot be written back; a whole one that no Long holds would come back as another.
                        JsonToken.NUMBER -> reader.nextString().let { n -> if (!n.toDouble().isFinite() || n.none { it in ".eE" } && n.toLongOrNull() == null) return false }
                        JsonToken.END_DOCUMENT -> return true
                        else -> reader.skipValue()
                    }
                    if (depth > MAX_DEPTH) return false
                }
            } catch (_: IOException) {
                return false
            } catch (_: NumberFormatException) {
                return false // what JsonReader throws for "\u00zz"
            }
        }

        private fun plain(json: JSONObject?): Map<String, Any?> = json?.keys()?.asSequence().orEmpty().associateWith { plainValue(json!!.get(it)) }

        /** For comparing: 2, 2L and 2.0 are one number, and lists and objects are what is in them. */
        private fun plainValue(value: Any?): Any? = when (value) {
            is JSONObject -> plain(value)
            is JSONArray -> (0 until value.length()).map { plainValue(value.get(it)) }
            is Int -> value.toLong()
            is Double -> value.toLong().takeIf { it.toDouble() == value } ?: value
            else -> value
        }
    }
}
