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

    /** Reading, the backup or the change failed. */
    Failed,
}

class NovaConfigException(val failure: NovaConfigFailure, message: String) : Exception(message)

/**
 * NOVA's settings on the console, as OrbisLink's `nova_setup.cpp` changes them. The file is never open for writing: the
 * new one is uploaded beside it, read back, and renamed over it only while it still holds what was merged into; a backup
 * is made first, only from a whole file, so at every moment one of the two is whole. What another app writes meanwhile
 * is merged into, not undone (FTP has no lock: a write between the last look and the rename is still lost). Blocking.
 *
 * shortcut: on a server that refuses to rename over a file (none is known on these consoles), a change cut between the
 * two renames and a NOVA started before the next one make its defaults the file and then the backup; look at the file
 * set aside first if such a server turns up. A lost file is made from this app's own backup before OrbisLink's, whichever
 * is newer; read their dates if both apps are ever seen to leave one.
 */
class NovaConfig(private val files: ConsoleFiles, private val pause: (Long) -> Unit = Thread::sleep) {

    /** Turns [settings] on, every other key kept; false when the console had them on already and nothing was written. */
    fun turnOn(settings: Set<NovaSetting>): Boolean {
        if (settings.isEmpty()) return false
        var before = "" // the last whole file seen there
        var why = ""
        var wrote = false
        var tries = 0
        while (true) {
            val current = try {
                read(PATH)
            } catch (e: FtpException) {
                throw NovaConfigException(if (tries == 0 && !e.final) NovaConfigFailure.NoAnswer else NovaConfigFailure.Failed, "could not read it: ${e.message}")
            }
            // Missing or empty: a change that stopped halfway leaves it so, and the backup is then the file.
            val lost = current.isNullOrBlank() || (tries > 0 && parse(current) == null)
            if (!lost) before = current else if (tries == 0) before = backup()
            val merged = merge(before, settings)
            if (!lost && plain(parse(current)) == plain(parse(merged))) return wrote
            if (tries == 3) {
                if (lost && before.isNotEmpty()) quietly { write(PATH, before, was = current.orEmpty()) }
                throw NovaConfigException(NovaConfigFailure.Failed, why)
            }
            try {
                if (!lost) write(BACKUPS.first(), current, was = null)
            } catch (e: FtpException) {
                throw NovaConfigException(NovaConfigFailure.Failed, "could not back it up: ${e.message}")
            }
            try {
                write(PATH, merged, was = current.orEmpty())
                wrote = true
                why = "it did not keep what was sent"
            } catch (e: FtpException) {
                why = "could not write it: ${e.message}"
                pause(200) // a refusal of a moment
            }
            tries++
        }
    }

    private fun backup(): String = try {
        BACKUPS.firstNotNullOfOrNull { path -> read(path)?.takeIf { parse(it) != null } }.orEmpty()
    } catch (e: FtpException) {
        throw NovaConfigException(NovaConfigFailure.Failed, "it is not there, and its backup could not be read: ${e.message}")
    }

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

    /** Null when it is not listed. A folder that does not list counts as not there only when the one above lists without it. */
    private fun listedSize(path: String): Long? {
        val folder = path.substringBeforeLast('/')
        val entries = try {
            files.listAll(folder)
        } catch (e: FtpException) {
            if (files.listAll(folder.substringBeforeLast('/')).any { it.name == folder.substringAfterLast('/') }) throw e
            return null
        }
        return entries.firstOrNull { it.name == path.substringAfterLast('/') }?.size
    }

    /** Replaces [path] whole, or leaves it as it was; with [was], only while it still holds that text ("" for none). */
    private fun write(path: String, text: String, was: String?) {
        // Names of this app's own: OrbisLink on a PC may be writing at this very moment.
        val part = "$path.orbislink-tv-new"
        try {
            quietly { files.makeDir(path.substringBeforeLast('/')) } // there already: fine
            files.store(part, text.toByteArray())
            if (read(part) != text) throw FtpException("the upload did not read back as it was sent", final = true)
            if (was != null && read(path).orEmpty() != was) throw FtpException("it is no longer what was read before", final = true)
            replace(part, path)
        } catch (e: FtpException) {
            quietly { files.delete(part) }
            throw e
        }
    }

    private fun replace(part: String, path: String) {
        try {
            return files.rename(part, path)
        } catch (e: FtpException) {
            if (!e.final) throw e
        }
        // Refused: perhaps over a file that is there. That one aside, then.
        val aside = "$path.orbislink-tv-old"
        quietly { files.delete(aside) } // one that a run that stopped here left in the way
        files.rename(path, aside)
        try {
            files.rename(part, path)
        } catch (e: FtpException) {
            quietly { files.rename(aside, path) }
            throw e
        }
        quietly { files.delete(aside) }
    }

    private fun quietly(step: () -> Unit) {
        try {
            step()
        } catch (_: FtpException) {
        }
    }

    companion object {
        const val PATH = "/data/nova/config.json"

        /** This app's own, then the one OrbisLink on a PC makes: whichever is whole when the file is lost. */
        internal val BACKUPS = listOf("$PATH.orbislink-tv-backup", "$PATH.orbislink-backup")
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

        /** Null for anything but a JSON object to the letter: org.json alone takes comments, 0x10 and text after the end. */
        private fun parse(text: String): JSONObject? = try {
            // A lone surrogate ("\ud800") has no UTF-8 to be written back in, and NOVA's own parser refuses it.
            if (strict(text)) JSONObject(text).takeIf { json -> json.toString().let { it.toByteArray().decodeToString() == it } } else null
        } catch (_: JSONException) {
            null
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
