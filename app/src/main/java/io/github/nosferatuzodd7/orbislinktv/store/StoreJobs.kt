// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.os.SystemClock
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.ConsoleFiles
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The Store's job under way, or how the last one ended, until it is [StoreJobs.taken]. [name]: what the job is about. */
sealed interface StoreJob {
    val console: Console
    val name: String

    /** Of what the job is about; "" for a tool, or when it is not known. */
    val titleId: String

    /** Asked for together with the same on other consoles: how it goes is said on their pages too. */
    val several: Boolean

    data class Running(
        override val console: Console,
        override val name: String,
        val stage: Stage = Stage.Checking,
        val doneBytes: Long = 0,
        val totalBytes: Long = 0,
        val bytesPerSecond: Long = 0,
        val cancelling: Boolean = false,
        /** False past the point where cancelling still stops anything. */
        val stoppable: Boolean = stage != Stage.Removing && stage != Stage.Deleting,
        /** A repair, which begins with that stage, in all of its stages. */
        val repairs: Boolean = stage == Stage.Looking,
        /** The installed version was removed for the new one. */
        val replaced: Boolean = false,
        /** Of the other devices, as it began. */
        val told: Told = Told(),
        override val titleId: String = "",
        override val several: Boolean = false,
    ) : StoreJob {
        /** Asked to stop, it only has to let go. */
        val canBeStopped get() = stoppable && !cancelling
    }

    data class Done(override val console: Console, override val name: String, val outcome: StoreOutcome, override val titleId: String = "", override val several: Boolean = false) : StoreJob
    data class Failed(override val console: Console, override val name: String, val error: StoreException, override val titleId: String = "", override val several: Boolean = false) : StoreJob
    data class Cancelled(override val console: Console, override val name: String, override val titleId: String = "", override val several: Boolean = false) : StoreJob

    /** Not begun, and nothing of it is on the console: [others] are on the same thing, and the person is asked first. [goOn]: with the yes, as [StoreJobs.start]. */
    data class Asks(
        override val console: Console, override val name: String, val stage: Stage, val others: List<OtherJob>, val told: Told,
        override val titleId: String = "", override val several: Boolean = false, val goOn: () -> Boolean,
    ) : StoreJob
}

/** As [running] is now, in the activity file's words. */
private fun ActivityJob.at(running: StoreJob.Running) = copy(
    state = when (running.stage) {
        Stage.Checking, Stage.Looking -> "waiting" // nothing of the console's is touched yet
        Stage.Sending -> "sending"
        Stage.Removing, Stage.Deleting -> "removing"
        Stage.Replacing, Stage.Installing, Stage.HomeScreen, Stage.Repairing -> "installing"
    },
    percent = if (running.totalBytes > 0) (running.doneBytes * 100 / running.totalBytes).toInt().coerceIn(0, 100) else -1,
    bytes = if (running.totalBytes > 0) running.totalBytes else -1,
)

private fun ActivityJob.ended(end: StoreJob) = copy(
    state = when {
        end is StoreJob.Done -> if (end.outcome.message == R.string.hbstore_install_followed) "handed" else "done"
        end is StoreJob.Failed -> if (end.error.maybeGoesOn || state == "installing" && end.error.failure == StoreFailure.ConsoleLost) "unconfirmed" else "failed"
        else -> "cancelled"
    },
)

/**
 * One Store job at a time, from one of these for the whole app: a console's FTP server does not take kindly to two, and neither does its Downloads list. The
 * work is blocking and runs on [io]; when [scope] ends the job is cancelled like by the user, cleaning up after itself.
 */
class StoreJobs(
    private val scope: CoroutineScope,
    /** The repository's: asked as each job begins, however long ago it was agreed to, and by [StoreWork] as it goes on. */
    private val isStill: suspend (Console, sure: Boolean) -> Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = SystemClock::elapsedRealtime, // goes on while the TV sleeps
) {
    private val _state = MutableStateFlow<StoreJob?>(null)
    val state: StateFlow<StoreJob?> = _state.asStateFlow()

    private val _waiting = MutableStateFlow<List<StoreJob.Running>>(emptyList())

    /** Asked for and not begun, in that order. They wait here, not in the page that asked, which may close. */
    val waiting: StateFlow<List<StoreJob.Running>> = _waiting.asStateFlow()

    private val readings = ConcurrentHashMap<String, Job>()

    /** A page's [reading] of [console]: one that waits begins after it, as the console's FTP server does not take kindly to two at once. */
    fun reads(console: Console, reading: Job) { readings[console.id] = reading }

    /** Whether a page is reading [console] now. */
    internal fun isRead(console: Console) = readings[console.id]?.isCompleted == false

    private val _untold = MutableStateFlow<List<StoreJob>>(emptyList())

    /** The ends nobody was told of before another job began, the oldest first. */
    val untold: StateFlow<List<StoreJob>> = _untold.asStateFlow()

    private val handed = ConcurrentHashMap<Pair<String, String>, Long>()

    /** [console] was given [titleId] to install, and how that goes cannot be followed. */
    internal fun handedOver(console: Console, titleId: String) { handed[console.id to titleId] = now() }

    /** What a console was last read to have, since the last job here with the same title. */
    private val there = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    /** [console] has it [installed], or no longer has what it was given. */
    internal fun arrived(console: Console, titleId: String, installed: Boolean = true) {
        handed.remove(console.id to titleId)
        if (installed) there += console.id to titleId
    }

    /**
     * Whether [titleId] was handed to [console] and nothing was heard since. Not for ever, as it may have failed there:
     * until the app's next start, or for so long that an install would have ended.
     */
    internal fun isOnItsWay(console: Console, titleId: String) = handed[console.id to titleId]?.let { now() - it < ON_ITS_WAY_MS } == true

    private val activities = ConcurrentHashMap<String, TvActivity>()

    /** What [own], this installation, says on [console], through its FTP server at [port]. */
    internal fun activity(console: Console, port: Int, own: String, files: (Int) -> ConsoleFiles): TvActivity {
        val at = files(port)
        val still = { sure: Boolean -> runBlocking { isStill(console, sure) } }
        return activities.getOrPut(console.id) { TvActivity(at, own, still, { isOnItsWay(console, it) }, { console.id to it in there }, replaces = !console.isPs5, now) }.at(at, still)
    }

    /** Where a job is said, and what it is there by its name ([JobControl.id]). */
    internal class Said(val activity: TvActivity, val job: (id: String) -> ActivityJob)

    /** False, and nothing done, while another job runs. [said]: null, nothing is said on the console. [known]: what the others do with the same thing, and the person agreed to. */
    internal fun start(
        console: Console, name: String, stage: Stage = Stage.Checking, titleId: String = "", said: Said? = null, known: List<OtherJob> = emptyList(), several: Boolean = false,
        work: (JobControl) -> StoreOutcome,
    ): Boolean {
        while (true) {
            val current = _state.value
            if (current is StoreJob.Running) return false
            if (current != null) _untold.update { it + current } // before it is out of the state, never in neither
            if (_state.compareAndSet(current, StoreJob.Running(console, name, stage, titleId = titleId, several = several))) break
            _untold.update { all -> all.filter { it !== current } }
        }
        scope.launch(io) {
            val id = randomHex(8)
            val now = { job: ActivityJob -> (_state.value as? StoreJob.Running)?.let(job::at) ?: job }
            val control = Control(console, id) { isActive }
            val end = try {
                if (!isStill(console, false)) throw StoreException(StoreFailure.ConsoleLost)
                val asks = said?.run {
                    val one = job(id)
                    val others = activity.begin(one, known)
                    scope.launch(io) { activity.follow(id, now) }
                    val same = others?.onTheSame(one).orEmpty()
                    val told = others?.told(one) ?: Told()
                    updateRunning { it.copy(told = told) }
                    control.check() // the reading may have taken long
                    // What a device at work is using is never deleted, whatever is answered. One that only waits may be closed for good: nobody promised news of it.
                    if (stage == Stage.Deleting) same.firstOrNull { it.job.running && !it.noNews }?.let { throw StoreException(StoreFailure.InUse, it.job.from) }
                    if (same.any { it.isNewTo(known) }) StoreJob.Asks(console, name, stage, same, told, titleId, several) { start(console, name, stage, titleId, said, same, several, work) } else null
                }
                asks ?: StoreJob.Done(console, name, foreseen { work(control) }, titleId, several)
            } catch (_: StoreCancelled) {
                StoreJob.Cancelled(console, name, titleId, several)
            } catch (e: StoreException) {
                StoreJob.Failed(console, name, e, titleId, several)
            }
            there -= console.id to titleId
            said?.activity?.change(id) { now(it).ended(end) } // before the next job can begin
            _state.value = end
        }.invokeOnCompletion { end ->
            // Never left running: the scope ended, maybe before the work began.
            if (end != null) _state.value = StoreJob.Cancelled(console, name, titleId, several)
        }
        return true
    }

    /** [one] begins with [begin], which is [start], after those that wait already, the job under way and a page's reading of its console. */
    fun queue(one: StoreJob.Running, begin: () -> Boolean) {
        _waiting.update { it + one }
        scope.launch {
            do {
                _waiting.first { all -> all.firstOrNull() === one || all.none { it === one } }
                _state.first { it !is StoreJob.Running }
                while (readings[one.console.id]?.isCompleted == false) readings[one.console.id]?.join()
            } while (!begun(one, begin))
        }
    }

    @Synchronized private fun begun(one: StoreJob.Running, begin: () -> Boolean): Boolean {
        if (_waiting.value.any { it === one } && !begin()) return false
        _waiting.update { all -> all.filter { it !== one } }
        return true
    }

    /** Whether [one] was still waiting: it never begins. */
    @Synchronized fun giveUp(one: StoreJob.Running): Boolean {
        val all = _waiting.value
        _waiting.value = all.filter { it !== one }
        return _waiting.value.size < all.size
    }

    /** The one of [titleId] on [console], or, without it, those asked for together: what waits never begins, and the one under way is cancelled, as [cancel]. */
    @Synchronized fun stop(titleId: String, console: Console? = null) {
        fun StoreJob.meant() = this.titleId == titleId && if (console == null) several else this.console.id == console.id
        _waiting.update { all -> all.filterNot { it.meant() } }
        updateRunning { if (it.stoppable && it.meant()) it.copy(cancelling = true) else it }
    }

    /** Each one under way, waiting or not told of yet; what begins is for a moment in two places, and is given as begun. */
    internal fun all(): List<StoreJob> = (_untold.value + listOfNotNull(_state.value)).let { begun ->
        begun + _waiting.value.filter { one -> begun.none { it is StoreJob.Running && it.console.id == one.console.id && it.titleId == one.titleId } }
    }

    /** The one on [console]. Takes effect between two blocks; a job past that point (see [StoreJob.Running.stoppable]) goes on to its end. */
    fun cancel(console: Console) = updateRunning { if (it.stoppable && it.console.id == console.id) it.copy(cancelling = true) else it }

    /** What [taken] gives next. */
    internal fun ended(console: Console): StoreJob? = _state.value?.takeIf { it !is StoreJob.Running && it.console.id == console.id } ?: _untold.value.firstOrNull { it.console.id == console.id }

    /** How the job on [console] ended, for the one who tells the user: it is given once. */
    internal fun taken(console: Console): StoreJob? = ended(console)?.takeIf(::took)

    /** Whether nobody had told the user of [end] before, who tells it now. */
    internal fun took(end: StoreJob): Boolean = _state.compareAndSet(end, null) || _untold.getAndUpdate { all -> all.filter { it !== end } }.any { it === end }

    private fun updateRunning(change: (StoreJob.Running) -> StoreJob.Running) {
        while (true) {
            val running = _state.value as? StoreJob.Running ?: return
            if (_state.compareAndSet(running, change(running))) return
        }
    }

    private companion object {
        const val ON_ITS_WAY_MS = 2 * 3_600_000L
    }

    private inner class Control(private val console: Console, override val id: String, private val active: () -> Boolean) : JobControl {
        private val samples = ArrayDeque<Pair<Long, Long>>()
        private var shown = 0L

        override fun check() {
            if (!active() || (_state.value as? StoreJob.Running)?.cancelling == true) throw StoreCancelled()
        }

        override fun isStill(sure: Boolean) = runBlocking { isStill(console, sure) }

        override fun at(stage: Stage, done: Long, total: Long, stoppable: Boolean) {
            val time = now()
            val told = _state.value as? StoreJob.Running
            val fresh = told?.stage != stage
            if (fresh) samples.clear()
            // Told a few times a second, not on every block; the speed is the last three seconds'.
            if (!fresh && told?.stoppable == stoppable && done < total && time - shown < 200) return
            shown = time
            samples.addLast(time to done)
            while (samples.size > 2 && time - samples.first().first > 3_000) samples.removeFirst()
            val (since, from) = samples.first()
            val speed = if (time - since >= 500) (done - from) * 1_000 / (time - since) else 0
            updateRunning { it.copy(stage = stage, doneBytes = done, totalBytes = maxOf(total, 0), bytesPerSecond = maxOf(speed, 0), stoppable = stoppable, replaced = it.replaced || stage == Stage.Replacing) }
        }
    }
}
