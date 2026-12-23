// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.updater.Downloader
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateException
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * How many times each PKG-Zone app was downloaded, for the PC's order, asked as the PC asks (`store_controller.cpp`): one
 * app every three seconds, for the store refuses more; three minutes after a refusal, and no more after the third; each
 * count is kept in [dir] for a week.
 */
internal class DownloadCounts(
    dir: File,
    private val web: Downloader,
    private val now: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = ::delay,
) {
    // {"LAPY00000": [2706838, <when, in milliseconds>]}
    private val kept = File(dir, "downloads.json")

    fun known(): Map<String, Long> = read().mapValues { it.value.first }

    suspend fun update(ids: List<String>) {
        val counts = read().toMutableMap()
        val due = ArrayDeque(ids.filter { id -> counts[id]?.second?.let { now() - it !in 0 until WEEK_MS } ?: true })
        var refusals = 0
        try {
            while (due.isNotEmpty()) {
                val count = ask(due.first())
                if (count == null) {
                    if (++refusals >= 3) return
                    pause(180_000)
                    continue
                }
                counts[due.removeFirst()] = count to now()
                if (due.size % 25 == 0) write(counts)
                pause(3_000)
            }
        } finally {
            write(counts)
        }
    }

    private fun ask(id: String): Long? = try {
        val answer = web.text("${PackageStore.BASE}/download.php?tid=$id&check=true", limit = 64 shl 10)
        JSONObject(answer).text("number_of_downloads").takeIf { Regex("[0-9]{1,15}").matches(it) }?.toLong()
    } catch (_: UpdateException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun read(): Map<String, Pair<Long, Long>> = try {
        val root = JSONObject(kept.readText())
        root.keys().asSequence().associateWith { id -> root.getJSONArray(id).let { it.getLong(0) to it.getLong(1) } }
    } catch (_: IOException) {
        emptyMap()
    } catch (_: JSONException) {
        emptyMap()
    }

    private fun write(counts: Map<String, Pair<Long, Long>>) {
        val root = JSONObject()
        for ((id, count) in counts) root.put(id, JSONArray(listOf(count.first, count.second)))
        runCatching { kept.replaceWith(root.toString().toByteArray()) } // only an order: lost, it is asked again
    }

    private companion object {
        const val WEEK_MS = 7 * 24 * 3_600_000L
    }
}
