// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.os.SystemClock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadTransport
import java.io.IOException
import java.security.SecureRandom
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

private const val DIR = "${StoreWork.ROOT}/activity"
private const val FORMAT = 1L
private const val HIGHEST = (1L shl 53) - 1 // what every JSON library keeps whole
private const val JOBS = 24
private const val HISTORY = 20
private const val PATHS = 2
private const val TITLE_CHARS = 120
private const val PATH_CHARS = 255
private const val WRITE_BYTES = 32 shl 10
private const val READ_BYTES = 64 shl 10
private const val LISTING_BYTES = 64 shl 10
private const val DEPTH = 256
private const val WRITE_MS = 10_000L
private const val FILES = 32
private const val FILES_A_TURN = 8
private const val NO_NEWS_READINGS = 2
private const val NO_NEWS_MS = 40_000L

private val HEX8 = Regex("[0-9a-f]{8}")
private val HEX16 = Regex("[0-9a-f]{16}")
private val TARGET = Regex("([0-9a-f]{16})?")
private val TITLE_ID = Regex("([A-Z0-9]{9})?")
private val FILE = Regex("([0-9a-f]{8})\\.json")

// The words of operation_cases.tsv: the operations it has a name for (op_<op>), and its column why.
private val OPS = words(
    """install_on_console install_pkg copy_to_console copy_to convert uninstall uninstall_update delete_pkg store_app store_app_remove store_pkg store_tool cheat_put
    cheat_remove patch_on patch_off payload_run payload_boot_on payload_boot_off capture_delete nova_connect nova_update nova_remove leftover_delete aside_restore""",
)
private val WHYS = words(
    """address_refused another_console app_changed boot boot_off cancel cancel_all cancel_game cheat close_first console_not_saved convert delete extra_address
    firmware_low history in_use install installed installer_cannot_stop installer_cannot_uninstall installer_silent leftover leftover_handed list_changed list_not_read
    may_not_read name_taken needs_pc needs_pc_or_phone needs_ps4 needs_ps5 never_by_ftp no_cheats_here no_game no_loader no_space no_update not_a_package not_a_payload
    nova nova_remove nova_settings older open_rpi other other_no_news other_version over_older own_task patch patch_off payload payload_too_big place_unknown playing
    previous_copy ps5_original_stays put_back_other queued remove replace restart_first task_of_nobody unconfirmed uninstall uninstall_update where_it_was_started""",
)
private val DEVICES = words("pc tv phone-pc phone-tv")
private val RUNNING = words("sending installing removing")
private val UNFINISHED = RUNNING + words("waiting paused handed asking")
private val ENDED = words("done failed cancelled unconfirmed")

private fun words(all: String) = all.split(Regex("\\s+")).toSet()

// Control and direction characters, and others that nobody sees.
private val HIDDEN = Regex(
    "[\\x{0}-\\x{1F}\\x{7F}-\\x{9F}\\x{AD}\\x{600}-\\x{605}\\x{61C}\\x{6DD}\\x{70F}\\x{8E2}\\x{180E}\\x{200B}-\\x{200F}\\x{2028}-\\x{202E}\\x{2060}-\\x{206F}\\x{FEFF}\\x{FFF9}-\\x{FFFB}" +
        "\\x{110BD}\\x{110CD}\\x{13430}-\\x{1343F}\\x{1BCA0}-\\x{1BCA3}\\x{1D173}-\\x{1D17A}\\x{E0000}-\\x{E007F}]",
)
private val HALF_A_CHARACTER = Regex("[\\x{D800}-\\x{DFFF}]")

// In this order: two halves with a hidden one between them would make a character that was never looked at.
private fun plain(text: String) = text.replace(HALF_A_CHARACTER, "\uFFFD").replace(HIDDEN, "")
private fun chars(text: String) = text.codePointCount(0, text.length)
private val NO_NAME = setOf("", ".", "..") // between two slashes: another way to write a path, which would not compare equal
private fun isPath(path: String) = path.startsWith("/") && path.split('/').drop(1).none(NO_NAME::contains) && chars(path) <= PATH_CHARS && plain(path) == path

private val JSON_PART = Regex(
    """[ \t\r\n]+|[\{\}\[\],:]|"(?:[^"\\\x00-\x1F]|\\(?:["\\/bfnrt]|u[0-9a-fA-F]{4}))*+"|-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?|true|false|null""",
).toPattern()

/** As the head of activity_cases.tsv says: every part as JSON writes it, and not too deep. [isJson] looks at their order, but forgives unknown escapes, TRUE, control characters and a byte order mark. */
private fun isJsonToTheLetter(text: String): Boolean {
    val part = JSON_PART.matcher(text)
    var end = 0
    var depth = 0
    while (part.find()) {
        if (part.start() != end) return false
        end = part.end()
        when (text[part.start()]) { '{', '[' -> if (++depth > DEPTH) return false; '}', ']' -> depth-- }
    }
    return end == text.length && isJson(text)
}

/** One job in an activity file, in the codes of the common table. [percent], [bytes]: -1 is not known. [target]: the start of the SHA-256 of what nexHEN was given. */
data class ActivityJob(
    val id: String,
    val op: String,
    val from: String,
    val state: String,
    val title: String,
    val titleId: String = "",
    val percent: Int = -1,
    val bytes: Long = -1,
    val paths: List<String> = emptyList(),
    val target: String = "",
    val why: String? = null,
) {
    val running: Boolean get() = state in RUNNING

    /** What to call it on the screen: a title with somebody's number in it is not in the file. */
    val name: String get() = title.ifEmpty { titleId }.ifEmpty { paths.firstOrNull().orEmpty() }

    /** Without what has the number of an account or of one of the console's users in it, as the PC app writes it: every device can read the file. */
    fun nameless() = copy(title = if (namesSomebody(plain(title))) "" else title, paths = paths.filterNot(::namesSomebody))
}

private val ACCOUNT = Regex("(?<![0-9a-zA-Z])[0-9a-fA-F]{16}(?![0-9a-zA-Z])") // SAVEDATA/<account>/…, and wherever it is in a name: "0011223344556677_save.zip"
private val USER = Regex("[0-9a-fA-F]{8}(?=\\.| \\(|\\z)") // /user/home/<user>/…, as the whole name: "1000ab0c (1).zip", not "12345678 Game"
private val DATE = Regex("(?:19|20)[0-9]{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12][0-9]|3[01])")

private fun namesSomebody(path: String): Boolean {
    val names = path.split('/')
    return names.withIndex().any { (i, name) ->
        val user = USER.matchAt(name, 0)?.value
        // In the folder for what is on its way, the names of the installation and of the job.
        val ours = (1..2).any { names.getOrNull(i - it) == "staging" && names.getOrNull(i - it - 1) == "orbislink" }
        !ours && (ACCOUNT.containsMatchIn(name) || user != null && (!DATE.matches(user) || names.getOrNull(i - 1) in setOf("home", "SAVEDATA")))
    }
}

/** What one reading of an activity file gives. */
sealed interface ActivityReading {
    /** A newer app's: nothing of it is read. */
    data object Newer : ActivityReading

    /** Cut, too big, another device's or not an activity file at all. */
    data object Damaged : ActivityReading
}

/**
 * What one installation says it has under way on one console, and what ended there ([history], the newest first): its file
 * in /data/orbislink/activity. [count] goes up at each write, [run] is another at each start of the app. [more]: unfinished
 * jobs that are not in [jobs], or not whole; over 0, what else it is doing is not known.
 */
data class ConsoleActivity(val run: String, val count: Long, val more: Long, val jobs: List<ActivityJob>, val history: List<ActivityJob>) : ActivityReading {
    companion object {
        /**
         * The file of [device]. Anyone on the network can write one, so it is only data: what is not as activity_cases.tsv says
         * is dropped (the PC app reads by the same table), and every text that comes back is plain text, to draw or to compare.
         */
        fun read(device: String, bytes: ByteArray): ActivityReading {
            if (bytes.size > READ_BYTES) return ActivityReading.Damaged
            val isText = try { isJsonToTheLetter(bytes.decodeToString(throwOnInvalidSequence = true)) } catch (_: CharacterCodingException) { false }
            val root = (if (isText) param(bytes) else null) ?: return ActivityReading.Damaged
            val format = root.whole("format", FORMAT..HIGHEST) ?: return ActivityReading.Damaged
            if (format > FORMAT) return ActivityReading.Newer
            val run = root.text("run")
            val jobs = root.optJSONArray("jobs")
            val history = root.optJSONArray("history")
            val count = root.whole("count", 0..HIGHEST)
            val more = root.whole("more", 0..HIGHEST)
            if (root.text("by") != device || !HEX8.matches(run) || jobs == null || history == null || count == null || more == null) return ActivityReading.Damaged
            val ids = HashSet<String>()
            fun taken(from: JSONArray, most: Int, states: Set<String>) =
                (0 until minOf(from.length(), most)).mapNotNull { at -> from.optJSONObject(at)?.let { job(it, states) }?.takeIf { ids.add(it.id) } }
            val shown = taken(jobs, JOBS, UNFINISHED)
            return ConsoleActivity(run, count, more + jobs.length() - shown.size, shown, taken(history, HISTORY, ENDED))
        }

        private fun job(from: JSONObject, states: Set<String>): ActivityJob? {
            fun said(key: String, valid: (String) -> Boolean) = (from.opt(key) as? String)?.takeIf(valid)
            return ActivityJob(
                id = said("id", HEX16::matches) ?: return null,
                op = said("op", OPS::contains) ?: return null,
                from = said("from", DEVICES::contains) ?: return null,
                state = said("state", states::contains) ?: return null,
                title = said("title") { chars(it) <= TITLE_CHARS }?.let(::plain) ?: return null,
                titleId = said("titleId", TITLE_ID::matches) ?: return null,
                percent = from.whole("percent", -1L..100)?.toInt() ?: return null,
                bytes = from.whole("bytes", -1..HIGHEST) ?: return null,
                paths = from.optJSONArray("paths")?.takeIf { it.length() <= PATHS }
                    ?.let { all -> (0 until all.length()).map { at -> (all.opt(at) as? String)?.takeIf(::isPath) ?: return null } } ?: return null,
                target = said("target", TARGET::matches) ?: return null,
                why = said("why", WHYS::contains),
            )
        }

        private fun JSONObject.whole(key: String, range: LongRange): Long? = when (val number = opt(key)) {
            is Int -> number.toLong()
            is Long -> number
            else -> null
        }?.takeIf { it in range }

        /**
         * The file of [device], within what a reader takes. What does not fit goes in this order: the oldest of [history], the
         * last of the [jobs] that are not running, the last of those that are; the jobs left out are counted for the others to see.
         */
        fun write(device: String, run: String, count: Long, jobs: List<ActivityJob>, history: List<ActivityJob>): ByteArray {
            val shown = jobs.toMutableList()
            val ended = history.take(HISTORY).toMutableList()
            while (true) {
                if (shown.size <= JOBS) {
                    val pathsLeftOut = shown.sumOf { it.paths.size - sayable(it.paths).size }
                    val file = JSONObject().put("format", FORMAT).put("by", device).put("run", run).put("count", count).put("more", jobs.size - shown.size + pathsLeftOut)
                        .put("jobs", JSONArray(shown.map(::json))).put("history", JSONArray(ended.map(::json))).toString().toByteArray()
                    if (file.size <= WRITE_BYTES) return file
                    if (ended.removeLastOrNull() != null) continue
                }
                shown.removeAt(shown.indexOfLast { !it.running }.takeIf { it >= 0 } ?: shown.lastIndex)
            }
        }

        private fun sayable(paths: List<String>) = paths.filter(::isPath).take(PATHS)

        private fun json(job: ActivityJob): JSONObject {
            val title = plain(job.title)
            return JSONObject().put("id", job.id).put("op", job.op).put("from", job.from).put("state", job.state).put("why", job.why?.takeIf(WHYS::contains))
                .put("title", if (chars(title) > TITLE_CHARS) title.substring(0, title.offsetByCodePoints(0, TITLE_CHARS)) else title)
                .put("titleId", job.titleId).put("percent", job.percent).put("bytes", job.bytes).put("paths", JSONArray(sayable(job.paths))).put("target", job.target)
        }
    }
}

/**
 * Whether the file is to be written now: [now], the jobs and the history as they are, against [said], those of the last try
 * ([written]: it went well), [sinceMs] ago. Before the first one: nothing said, and written. How far a job is, is no change.
 */
fun activityDue(said: List<ActivityJob>, now: List<ActivityJob>, written: Boolean, sinceMs: Long): Boolean {
    fun changes(jobs: List<ActivityJob>) = jobs.map { it.copy(percent = 0, bytes = 0) }
    return changes(now) != changes(said) || sinceMs >= WRITE_MS && (!written || now.any { it.running })
}

private val thisRun = hex(ByteArray(4).also(SecureRandom()::nextBytes))

/**
 * Writes what [own], this installation, is doing on one console. Only after the person's yes: a question still open, or one
 * answered with no, leaves nothing there. [isStill] says for sure that it is that console, and is asked at each change with its connection open.
 */
class ActivityWriter(@Volatile var files: ConsoleFiles, private val own: String, private val isStill: () -> Boolean, private val run: String = thisRun) {
    private var count = 0L
    private var hasFolder = false

    /** Whether it is there now. Never throws: no job stops for it. */
    fun write(jobs: List<ActivityJob>, history: List<ActivityJob>): Boolean = try {
        val arriving = "$DIR/$own.new"
        val name = "$DIR/$own.json"
        if (!hasFolder) for (folder in listOf(StoreWork.ROOT, DIR)) sure { files.makeDir(folder) }
        hasFolder = true
        sure { files.store(arriving, ConsoleActivity.write(own, run, ++count, jobs, history)) }
        try {
            sure { files.rename(arriving, name) }
        } catch (e: FtpException) {
            if (!e.final || e.passing) throw e
            sure { files.delete(name) }
            sure { files.rename(arriving, name) }
        }
        true
    } catch (_: IOException) {
        hasFolder = false
        false
    }

    private fun sure(change: () -> Unit) = files.asking({ if (!isStill()) throw FtpException("the console did not say that it is still there") }, change)
}

/** What another installation says. [noNews]: it has jobs running and its count stood still; they may have stopped halfway. */
data class OtherDevice(val id: String, val says: ConsoleActivity, val noNews: Boolean)

/**
 * The other installations at work on a console. [unknown]: one may be doing what is not here (the table's `no_activity`).
 * [newer]: one has a newer app, which is a reason for it. [elsewhere]: another console has the address now, and nothing of it was read.
 */
data class OtherDevices(val devices: List<OtherDevice>, val unknown: Boolean, val newer: Boolean, val elsewhere: Boolean = false)

/** A job that [device] did not end, on the same thing as one of ours. */
data class OtherJob(val device: String, val job: ActivityJob, val noNews: Boolean) {
    /** Whether [known], what a question said, is not all there is to know of it: it is another one, or it is at work after all. */
    fun isNewTo(known: List<OtherJob>) = known.none { it.device == device && it.job.id == job.id && (noNews || !it.noNews) }
}

/** What is told of the others and asks nothing. [sending]: from where one is sending something else there. */
data class Told(val unknown: Boolean = false, val newer: Boolean = false, val sending: String? = null)

/** Their jobs on the same title as [one]'s, or with a path that is one of its, is inside it or has it inside. */
internal fun OtherDevices.onTheSame(one: ActivityJob): List<OtherJob> = devices.flatMap { other -> other.says.jobs.filter { it.meets(one) }.map { OtherJob(other.id, it, other.noNews) } }

internal fun OtherDevices.told(one: ActivityJob) =
    Told(unknown, newer, devices.filterNot { it.noNews }.flatMap { it.says.jobs }.firstOrNull { it.state == "sending" && !it.meets(one) }?.from)

private fun ActivityJob.meets(one: ActivityJob) =
    titleId.isNotEmpty() && titleId == one.titleId || paths.any { mine -> one.paths.any { mine == it || mine.startsWith("$it/") || it.startsWith("$mine/") } }

/**
 * Follows the activity files that the others keep on one console, [own] (this installation's) left out; never writes. Its
 * owner calls [turn] in turn with the other readings, from one thread at a time, through [files] that are still that console's.
 */
class ActivityReader(@Volatile var files: PayloadTransport, private val own: String, private val now: () -> Long = SystemClock::elapsedRealtime) {
    /** One file. */
    private class Seen {
        var says: ConsoleActivity? = null
        var newer = false

        /**
         * Its size and date in the listing when it was read; null: to be read. Only ever compared with the next.
         * shortcut: LIST's dates are of minutes, so a change of the same size in the same minute is seen at the next write, or when all are read; read a changed file once more a minute later if a screen needs it.
         */
        var stamp: Pair<Long, String>? = null
        var turn = 0
        var bad = 0

        /** The console did not give it the last time: what it says stays, and may be old. */
        var unread = false

        /** When its count last went up; the readings since, when the last of them was, and the last that got an answer. */
        var newsAt = 0L
        var still = 0
        var stillAt = 0L
        var sameAt = 0L

        /** The listings in a row without it, and when the first was. */
        var missed = 0
        var missedAt = 0L

        val running get() = says?.jobs.orEmpty().any { it.running }
    }

    private val known = LinkedHashMap<String, Seen>()
    private var turns = 0
    private var answered = false

    /**
     * Lists the folder and reads some of its files: at most [FILES_A_TURN], or with [everything], for right before the console is
     * touched, all of them. Null: the console's files never answered, so nothing is known of the others, and that alone is no reason to say so.
     */
    fun turn(everything: Boolean = false): OtherDevices? {
        turns++
        val listed = try {
            files.list(DIR, LISTING_BYTES).mapNotNull { file -> device(file.name)?.let { it to file } }.toMap() - own
        } catch (e: FtpException) {
            if (!e.final) return unanswered(everything)
            if (e.missing) emptyMap() else null // too long, or refused: only the known names are followed
        }
        answered = true
        if (listed != null) notice(listed)
        val here = if (listed == null) known else known.filterKeys { it in listed }
        for ((device, seen) in if (everything) here.entries.toList() else chosen(here, listed)) if (!read(device, seen, listed?.get(device))) return unanswered(everything)
        return state(everything, unknown = listed == null || listed.keys.any { it !in known })
    }

    /**
     * A reading that got no answer is one without news too: a device would be at work for ever on a console that is off. Only to show, though: before
     * the console is touched its count must have been read, as a server with no room turns away whoever asks while that device is at work.
     */
    fun unanswered(everything: Boolean = false): OtherDevices? {
        for (seen in known.values) seen.isStill()
        return if (answered) state(everything, unknown = true) else null
    }

    private fun Seen.isStill() {
        still++
        stillAt = now()
    }

    /** The known ones keep their places, so that thousands of false files cannot take them. */
    private fun notice(listed: Map<String, FtpEntry>) {
        for (seen in known.filterKeys { it !in listed }.values) if (seen.missed++ == 0) seen.missedAt = now()
        known.values.removeAll { it.missed >= NO_NEWS_READINGS && now() - it.missedAt >= NO_NEWS_MS }
        for (device in listed.keys) if (device in known || known.size < FILES) known.getOrPut(device, ::Seen).missed = 0
    }

    /** Those with running jobs, then the new and the changed, each in turn; one place is always the latter's. */
    private fun chosen(here: Map<String, Seen>, listed: Map<String, FtpEntry>?): List<Map.Entry<String, Seen>> {
        val (running, quiet) = here.entries.sortedBy { it.value.turn }.partition { it.value.running }
        val due = quiet.filter { (device, seen) -> seen.stamp == null || listed != null && listed.getValue(device).stamp() != seen.stamp }
        return (running.take(if (due.isEmpty()) FILES_A_TURN else FILES_A_TURN - 1) + due).take(FILES_A_TURN)
    }

    /** False when the console does not answer: each file more would be a wait of many seconds. */
    private fun read(device: String, seen: Seen, entry: FtpEntry?): Boolean {
        seen.turn = turns
        var answers = true
        val reading = try {
            if (entry != null && entry.size > READ_BYTES) ActivityReading.Damaged else ConsoleActivity.read(device, files.fetch("$DIR/$device.json", READ_BYTES))
        } catch (e: FtpException) {
            if (e.missing) return true // between its delete and its rename
            answers = e.final
            null
        }
        seen.unread = reading == null
        seen.bad = when (reading) { null -> seen.bad; ActivityReading.Damaged -> seen.bad + 1; else -> 0 }
        seen.stamp = if (reading == null || seen.bad == 1) null else entry?.stamp() ?: seen.stamp
        if (reading == null || seen.bad == 1) return answers
        val before = seen.says
        val says = reading as? ConsoleActivity
        if (says != null && before != null && says.run == before.run && says.count <= before.count) {
            seen.isStill()
            seen.sameAt = seen.stillAt
        } else {
            seen.newsAt = now()
            seen.still = 0
        }
        seen.says = says
        seen.newer = reading == ActivityReading.Newer
        return answers
    }

    private fun state(everything: Boolean, unknown: Boolean) = OtherDevices(
        known.mapNotNull { (device, seen) ->
            seen.says?.let { OtherDevice(device, it, noNews = seen.running && seen.still >= NO_NEWS_READINGS && (if (everything) seen.sameAt else seen.stillAt) - seen.newsAt >= NO_NEWS_MS) }
        },
        unknown = unknown || known.values.any { seen -> seen.says.let { it == null || it.more > 0 } || seen.unread || everything && seen.bad > 0 },
        newer = known.values.any { it.newer },
    )

    companion object {
        /** Whose activity file [name] is; null when it is none. */
        fun device(name: String): String? = FILE.matchEntire(name)?.groupValues?.get(1)

        private fun FtpEntry.stamp() = size to modified
    }
}

/**
 * What this TV says of its own jobs on one console, and what the others do there with the same things. One a console for the app's whole run
 * ([StoreJobs.activity]), wherever it answers ([at]): its file's count and history must go on, and a device's silence is of many readings.
 * What ended is only in that file, read before a job is added to it: nothing of it is kept on the TV.
 */
internal class TvActivity(
    files: ConsoleFiles,
    private val own: String,
    @Volatile private var isStill: (sure: Boolean) -> Boolean,
    private val isOnItsWay: (titleId: String) -> Boolean,
    private val isThere: (titleId: String) -> Boolean,
    /** Its installer may remove the version there for the new one: after an end that nobody saw, what is there may be the old one. */
    private val replaces: Boolean,
    private val now: () -> Long,
) {
    private val writer = ActivityWriter(files, own, { isStill(true) }, run = randomHex(4))
    private val reader = ActivityReader(files, own, now)

    /** This run's jobs that the file may not have as they are, the newest first: changed without waiting for a write under way. */
    private val jobs = MutableStateFlow(emptyList<ActivityJob>())

    /** What the file had before [jobs]; null: to be read. */
    private var past: List<ActivityJob>? = null
    private var said = emptyList<ActivityJob>()
    private var written = true
    private var triedAt = 0L

    /** The console may have another address by now, or another jailbreak's port. Never waits for what is under way. */
    fun at(files: ConsoleFiles, isStill: (sure: Boolean) -> Boolean) = apply {
        writer.files = files
        reader.files = files
        this.isStill = isStill
    }

    private val ActivityJob.goesOn get() = running || state == "waiting"
    private fun all() = jobs.value + past.orEmpty()

    @Synchronized private fun isSaid() = written && !activityDue(said, all(), written = true, sinceMs = 0)

    /**
     * After the person's yes and before the work's first step: what the others are doing, null when nothing says. With none on the same thing that
     * is new to what the person [known], [one] is said to be about to begin, and they are read once more: of two that begin at once, one sees the
     * other. Something new then takes it back.
     */
    @Synchronized fun begin(one: ActivityJob, known: List<OtherJob>): OtherDevices? {
        fun OtherDevices.stop() = onTheSame(one).any { it.isNewTo(known) }
        if (isSaid()) {
            jobs.value = emptyList()
            past = null
            said = emptyList()
        }
        // The last reading may be of long ago: a second one now tells whether those on the same thing still give news.
        val before = others()?.let { if (it.stop()) others() ?: it else it }
        if (before?.stop() == true) return before
        jobs.update { listOf(one) + it }
        if (before == null) return null // each try more is a wait of many seconds: [follow] says it, if it can be said
        write()
        val after = others() ?: return before
        if (after.stop()) {
            jobs.update { all -> all.filter { it.id != one.id } }
            write()
        }
        return after
    }

    private fun others() = if (isStill(false)) reader.turn(everything = true) else null

    /** What the others are doing, for a page that shows it: a light reading, and a job that begins meanwhile waits for it. */
    @Synchronized fun look(): OtherDevices? = if (isStill(false)) reader.turn() else (reader.unanswered() ?: OtherDevices(emptyList(), unknown = true, newer = false)).copy(elsewhere = true)

    /** What became of the job [id]; once it ended it stays so. */
    fun change(id: String, to: (ActivityJob) -> ActivityJob) = jobs.update { all -> all.map { if (it.id == id && it.goesOn) to(it) else it } }

    /** The last package that the console was given of a title, and nobody saw the end of, is done once the console has it. */
    private fun tellArrived() {
        val arrived = all().filter { it.op == "store_pkg" && isThere(it.titleId) }.groupBy { it.titleId }.values
            .mapNotNull { given -> given.takeWhile { it.state != "done" }.firstOrNull { it.state == "handed" || it.state == "unconfirmed" && !replaces }?.id }
        fun List<ActivityJob>.told() = map { if (it.id in arrived) it.copy(state = "done") else it }
        jobs.update { it.told() }
        past = past?.told()
    }

    /** Says how the job [id] goes, [to] as in [change], until its end is there, or cannot be. On a coroutine of its own: no write holds the job up. */
    suspend fun follow(id: String, to: (ActivityJob) -> ActivityJob) {
        var left = LAST_TRIES_MS / LOOK_MS
        while (left > 0) {
            change(id, to)
            write()
            if (jobs.value.none { it.id == id && it.goesOn }) if (isSaid()) return else left--
            delay(LOOK_MS)
        }
    }

    @Synchronized private fun write() {
        tellArrived()
        if (!activityDue(said, all(), written, now() - triedAt)) return
        if (past == null) past = before()
        tellArrived()
        said = all()
        written = past != null && said.map(ActivityJob::nameless).partition { it.state in ENDED }.let { (ended, unfinished) -> writer.write(unfinished, ended) }
        triedAt = now()
    }

    /** What the file says now. What an earlier run did not see the end of may have gone either way. Null: no answer, and its history would be lost. */
    private fun before(): List<ActivityJob>? {
        fun read(name: String) = writer.files.run { asking({ if (!isStill(true)) throw FtpException("the console did not say that it is still there") }) { fetch("$DIR/$own.$name", READ_BYTES) } }
        val mine = try {
            val bytes = try { read("json") } catch (e: FtpException) { if (e.missing) read("new") else throw e } // closed between the delete and the rename
            ConsoleActivity.read(own, bytes) as? ConsoleActivity
        } catch (e: FtpException) {
            if (!e.final || e.passing) return null
            null
        } ?: return emptyList()
        return mine.jobs.map { if (it.state == "handed" && (isOnItsWay(it.titleId) || isThere(it.titleId))) it else it.copy(state = "unconfirmed") } + mine.history
    }

    private companion object {
        const val LOOK_MS = 500L
        const val LAST_TRIES_MS = 60_000L // the console may be gone for good
    }
}
