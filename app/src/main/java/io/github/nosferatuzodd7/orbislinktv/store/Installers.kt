// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.util.JsonReader
import android.util.JsonToken
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import java.io.IOException
import java.io.StringReader
import java.net.InetAddress
import java.net.URLEncoder
import org.json.JSONException
import org.json.JSONObject

/** How an install is going, as the console's installer says it. [waits]: for others before it in its queue, or paused there. */
internal data class InstallStep(val finished: Boolean, val doneBytes: Long = 0, val totalBytes: Long = 0, val percent: Double = 0.0, val waits: Boolean = false)

/**
 * A console's package installer. The routes, requests and replies are interface facts from OrbisLink's
 * docs/PROVIDERS.md, read there in each project's own source at the commit named below, and its fixtures
 * (tests/fixtures/providers) are the tests' here. None was tried on a console from the TV yet. Failures are
 * [StoreException]s: [silent] when nothing answers on the port.
 */
internal abstract class Installer(val http: ConsoleHttp, val silent: StoreFailure) {
    /** Installs a file already on the console, by its path; otherwise it wants an address to download from. */
    abstract val takesPath: Boolean

    /** Can remove an installed title: without it, a title must be deleted on the console before its update. */
    open val uninstalls = false

    /** Can be told to stop once it started. */
    open val stops = true

    /** Called once the installer took the request, by one whose [install] goes on after that. */
    var taken: () -> Unit = {}

    /** The TV's own address towards the console, known once [check] has passed. */
    var local: InetAddress? = null
        internal set

    /** That it answers, and as itself: asked first, so a long upload does not end at an installer that is closed. */
    abstract fun check()

    /** Starts installing [target] (a path or an address); what it returns names the task in the calls below. */
    abstract fun install(target: String): String

    /** Null when it does not say: it cannot, or the task is gone from its list. */
    open fun progress(task: String): InstallStep? = null

    /** Stops the task and takes it off the installer's list. False when that is not certain: it may still be installing. */
    open fun stop(task: String): Boolean = false

    open fun uninstall(titleId: String): Unit = throw StoreException(StoreFailure.DeleteFirst)

    protected fun ask(call: ConsoleHttp.() -> ConsoleHttp.Reply): ConsoleHttp.Reply = try {
        http.call().also { local = it.local }
    } catch (e: IOException) {
        throw StoreException(silent).apply { initCause(e) }
    }

    companion object {
        fun of(kind: PackageInstaller, http: ConsoleHttp): Installer = when (kind) {
            PackageInstaller.Rpi -> RpiInstaller(http)
            PackageInstaller.NexhenPs4 -> NexhenInstaller(http)
            // A PS5 refused the package by its path on the console (0x80B2150F, seen by the PC app) and took it from an address.
            PackageInstaller.NexhenPs5 -> NexhenInstaller(http, takesPath = false)
            PackageInstaller.EtahenDpi2 -> EtahenInstaller(http)
            PackageInstaller.Prospero, PackageInstaller.ProsperoUnderOnionhen -> ProsperoInstaller(http)
            PackageInstaller.OnionhenPage -> throw StoreException(StoreFailure.OnionhenPage)
        }

        /** The console's own words, cut to something a sentence can hold. */
        internal fun refusal(words: String): StoreException =
            StoreFailure.codeIn(words)?.let(StoreFailure::ofCode)
                ?: StoreException(StoreFailure.Refused, words.filter { !it.isISOControl() && it.category != CharCategory.FORMAT }.trim().take(120).ifEmpty { "?" })
    }
}

/**
 * flatz's Remote Package Installer (`f128341`), open on a PS4 beside GoldHEN. Its replies are not quite JSON (numbers
 * in hexadecimal without quotes), so the few fields needed are looked up by name.
 */
internal class RpiInstaller(http: ConsoleHttp) : Installer(http, StoreFailure.RpiClosed) {
    override val takesPath = false
    override val uninstalls = true

    override fun check() {
        val reply = call("is_exists", """{ "title_id": "CUSA00000" }""", failing = true).trim()
        val says = when (text(reply, "status")) {
            "success" -> "\"exists\""
            "fail" -> "\"error" // or "error_code"
            else -> null
        }
        if (says == null || says !in reply || !reply.startsWith("{") || !reply.endsWith("}")) throw StoreException(StoreFailure.InstallerChanged)
    }

    override fun install(target: String): String =
        number(call("install", """{ "type": "direct", "packages": ["$target"] }"""), "task_id")?.toString() ?: throw StoreException(StoreFailure.InstallerChanged)

    override fun progress(task: String): InstallStep? {
        val reply = call("get_task_progress", """{ "task_id": $task }""", failing = true)
        if (text(reply, "status") != "success") return null
        val error = number(reply, "error") ?: 0
        if (error != 0L) throw StoreFailure.ofCode(error and 0xFFFFFFFF)
        val total = number(reply, "length_total") ?: 0
        val done = number(reply, "transferred_total") ?: 0
        return InstallStep(finished = total > 0 && done >= total, done, total)
    }

    // The task leaves the console's Downloads list too, so the next try is not refused as a duplicate.
    // Refusing is an answer: there is no such task any more.
    override fun stop(task: String): Boolean =
        listOf("stop_task", "unregister_task").map { runCatching { call(it, """{ "task_id": $task }""", failing = true) }.isSuccess }.all { it }

    override fun uninstall(titleId: String) {
        val id = """{ "title_id": "$titleId" }"""
        if (text(call("is_exists", id, failing = true), "exists") == "false") return
        call("uninstall_patch", id, failing = true) // most have none
        call("uninstall_game", id)
    }

    private fun call(command: String, body: String, failing: Boolean = false): String {
        val reply = ask { postJson("/api/$command", body) }.body
        val status = text(reply, "status") ?: throw StoreException(StoreFailure.InstallerChanged)
        if (status == "success" || failing) return reply
        throw number(reply, "error_code")?.let { StoreFailure.ofCode(it and 0xFFFFFFFF) } ?: refusal(text(reply, "error").orEmpty())
    }

    private fun text(reply: String, name: String) = Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(reply)?.groupValues?.get(1)

    private fun number(reply: String, name: String): Long? =
        Regex("\"$name\"\\s*:\\s*(?:0[xX]([0-9A-Fa-f]{1,15})|(-?\\d{1,18}))").find(reply)?.let { m ->
            m.groupValues[1].takeIf { it.isNotEmpty() }?.toLong(16) ?: m.groupValues[2].toLong()
        }
}

/** To the letter: [JSONObject] also takes numbers in hexadecimal, words without quotes and anything after the end. */
internal fun isJson(body: String): Boolean = try {
    JsonReader(StringReader(body)).run { skipValue(); peek() == JsonToken.END_DOCUMENT }
} catch (_: Exception) { // JsonReader also throws others: "/" and a \u that is no code
    false
}

/** nexHEN's package server (v1.05 `0b15de9`, v1.10 `b27d091`): port 12800 on the PS4, 9090 on the PS5. */
internal class NexhenInstaller(http: ConsoleHttp, override val takesPath: Boolean = true) : Installer(http, StoreFailure.NexhenSilent) {
    private var id: Long? = null

    companion object {
        /** All its list says of a package the console refused; the console's code is only in [LOG]. */
        const val NOT_STARTED = "Install failed to start"
        const val LOG = "/data/nexHEN/logs/daemon.txt"

        /** The console's code for the last install of [target] that did not start: "[PKG] InstallByPackage failed for <target>: 0x80B21104". */
        fun refusalIn(log: String, target: String): Long? =
            log.substringAfterLast("InstallByPackage failed for $target: ", "").lineSequence().first().let(StoreFailure::codeIn)
    }

    override fun check() {
        val reply = ask { get("/state") }
        val queue = reply.status == 200 && isJson(reply.body) && parse(reply.body).optJSONArray("items").let { list ->
            list != null && (0 until list.length()).all { i -> list.optJSONObject(i).let { it?.opt("id") is Number && it.opt("state") is String } }
        }
        if (!queue) throw StoreException(StoreFailure.InstallerChanged)
    }

    override fun install(target: String): String {
        // JSONObject writes "/" as "\/". nexHEN 1.50 undoes that: this only keeps the body the same as the PC's, which was seen working.
        val reply = ask { postJson("/api/install", JSONObject().put("target", target).toString().replace("\\/", "/")) }.body
        val json = parse(reply)
        when (json.text("status")) {
            "success" -> return target
            "fail" -> throw refusal(json.text("error"))
            else -> throw StoreException(StoreFailure.InstallerChanged)
        }
    }

    // Its reply to an install has no id: found by its target the first time, by whichever call comes first (the newest,
    // an earlier try may still be listed), and by its id too from then on: started again,
    // it may give that number to another.
    private fun find(target: String): JSONObject? {
        val item = items(ask { get("/state") }.body).lastOrNull {
            if (id == null) it.text("target") == target else it.optLong("id", -1) == id && it.text("target") in listOf(target, "")
        }
        id = item?.optLong("id", -1)?.takeIf { it >= 0 }
        return item
    }

    override fun progress(task: String): InstallStep? {
        val item = find(task) ?: return null
        if (item.text("state") == "error") throw refusal(item.text("msg"))
        val state = item.text("state")
        return InstallStep(finished = state == "done", percent = item.optDouble("pct", 0.0), waits = state == "waiting" || state == "paused")
    }

    // It cancels in its own time ("Cancelling...") and ignores an id it does not know: only its list tells.
    override fun stop(task: String): Boolean = try {
        if (id == null) find(task)
        id?.let { item ->
            ask { postJson("/cancel?id=$item", "") }
            items(ask { postJson("/remove?id=$item", "") }.body).none { it.optLong("id", -1) == item }
        } ?: true
    } catch (_: StoreException) {
        false
    }

    private fun items(body: String): List<JSONObject> {
        val list = parse(body).optJSONArray("items") ?: throw StoreException(StoreFailure.InstallerChanged)
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
    }

    private fun parse(body: String): JSONObject = try {
        JSONObject(body)
    } catch (_: JSONException) {
        throw StoreException(StoreFailure.InstallerChanged)
    } catch (_: StackOverflowError) { // hundreds of thousands of arrays, one in another
        throw StoreException(StoreFailure.InstallerChanged)
    }
}

/** etaHEN's Direct Package Installer v2 (2.5B, `dafa13b`): one form, one line of text back, and nothing to follow it by. */
internal class EtahenInstaller(http: ConsoleHttp) : Installer(http, StoreFailure.DpiOff) {
    override val takesPath = true
    override val stops = false

    override fun check() {
        val reply = ask { get("/") }
        if (reply.status == 200 && "<title>OnionHEN Package Installer</title>" in reply.body) throw StoreException(StoreFailure.OnionhenPage)
        if (reply.status != 200 || "DPIv2" !in reply.body || "OnionHEN" in reply.body) throw StoreException(StoreFailure.InstallerChanged)
    }

    override fun install(target: String): String {
        val reply = ask { postForm("/", "url=" + URLEncoder.encode(target, "UTF-8")) }.body.trim()
        return when {
            reply.startsWith("SUCCESS") -> target
            // Its reply ends with the target; only the code or the words before it are the console's.
            reply.startsWith("FAILED") -> throw refusal(reply.removePrefix("FAILED:").substringBefore(" for URL"))
            else -> throw StoreException(StoreFailure.InstallerChanged)
        }
    }
}

/**
 * Prospero Manager (1.1 to 1.2.1, `231363b`), a payload on a PS5: one install at a time, followed only until the console has
 * queued it. Its later word is not asked for, as it may be of another's install.
 */
internal class ProsperoInstaller(
    http: ConsoleHttp,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) : Installer(http, StoreFailure.ProsperoSilent) {
    override val takesPath = true
    override val stops = false

    override fun check() {
        val reply = ask { get("/api/pkg/status") }
        if (reply.status != 200 || phaseIn(parse(reply.body)) == null) throw StoreException(StoreFailure.InstallerChanged)
    }

    override fun install(target: String): String {
        // The body as nexHEN's: the same as the PC's.
        val reply = ask { postJson("/api/pkg/install", JSONObject().put("path", target).toString().replace("\\/", "/")) }
        val json = parse(reply.body)
        if (reply.status == 409) throw StoreException(StoreFailure.InstallerBusy)
        if (reply.status != 200) throw json?.text("error")?.ifEmpty { null }?.let(::refusal) ?: StoreException(StoreFailure.InstallerChanged)
        if (json?.optBoolean("ok") != true) throw StoreException(StoreFailure.InstallerChanged)

        taken()
        // From here on the console may be reading the file: only its own refusal of this package, or a payload that was closed, ends it.
        val until = now() + HAND_OVER_MS
        var title = ""
        var silences = 0
        while (now() < until) {
            sleep(POLL_MS)
            val said = try {
                parse(ask { get("/api/pkg/status") }.body).also { silences = 0 }
            } catch (e: StoreException) {
                if (e.failure != silent) break // who is at the address could not be told
                if (++silences == SILENCES) throw e
                continue
            }
            // Another device's install came after it. shortcut: one of the same title, without a title, or that comes between two looks, is not told apart; when the payload gives an install a name.
            val named = said?.text("title").orEmpty()
            if (title.isNotEmpty() && named.isNotEmpty() && named != title) break
            title = title.ifEmpty { named }
            when (phaseIn(said)) {
                "error" -> throw refusal(said!!.text("error"))
                "queued", null -> break
            }
        }
        return target
    }

    private fun phaseIn(json: JSONObject?): String? = json?.opt("phase") as? String

    private fun parse(body: String): JSONObject? = if (!isJson(body)) null else try {
        JSONObject(body)
    } catch (_: JSONException) {
        null
    } catch (_: StackOverflowError) {
        null
    }

    private companion object {
        /** As long as the PC waits. */
        const val HAND_OVER_MS = 120_000L
        const val POLL_MS = 400L
        const val SILENCES = 3
    }
}
