// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import android.os.SystemClock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.ui.store.StoreStep.Stage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The Store's job under way, or how the last one ended, until it is [StoreJobs.taken]. [name]: what the job is about. */
sealed interface StoreJob {
    val console: Console
    val name: String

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
    ) : StoreJob {
        /** Asked to stop, it only has to let go. */
        val canBeStopped get() = stoppable && !cancelling
    }

    data class Done(override val console: Console, override val name: String, val outcome: StoreOutcome) : StoreJob
    /** [titleId]: of what it was installing, "" for any other job. */
    data class Failed(override val console: Console, override val name: String, val error: StoreException, val titleId: String = "") : StoreJob
    data class Cancelled(override val console: Console, override val name: String) : StoreJob
}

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

    /** The ends nobody was told of before another job began, by console. */
    private val untold = ConcurrentHashMap<String, StoreJob>()

    private val handed = ConcurrentHashMap<Pair<String, String>, Long>()

    /** [console] was given [titleId] to install, and how that goes cannot be followed. */
    internal fun handedOver(console: Console, titleId: String) { handed[console.id to titleId] = now() }

    /** [console] said how it went, or no longer has what it was given. */
    internal fun arrived(console: Console, titleId: String) { handed -= console.id to titleId }

    /**
     * Whether [titleId] was handed to [console] and nothing was heard since. Not for ever, as it may have failed there:
     * until the app's next start, or for so long that an install would have ended.
     */
    internal fun isOnItsWay(console: Console, titleId: String) = handed[console.id to titleId]?.let { now() - it < ON_ITS_WAY_MS } == true

    /** False, and nothing done, while another job runs. */
    internal fun start(console: Console, name: String, stage: Stage = Stage.Checking, titleId: String = "", work: (JobControl) -> StoreOutcome): Boolean {
        while (true) {
            val current = _state.value
            if (current is StoreJob.Running) return false
            if (_state.compareAndSet(current, StoreJob.Running(console, name, stage))) {
                if (current != null) untold[current.console.id] = current
                break
            }
        }
        scope.launch(io) {
            _state.value = try {
                if (!isStill(console, false)) throw StoreException(StoreFailure.ConsoleLost)
                StoreJob.Done(console, name, foreseen { work(Control(console) { isActive }) })
            } catch (_: StoreCancelled) {
                StoreJob.Cancelled(console, name)
            } catch (e: StoreException) {
                StoreJob.Failed(console, name, e, titleId)
            }
        }.invokeOnCompletion { end ->
            // Never left running: the scope ended, maybe before the work began.
            if (end != null) _state.value = StoreJob.Cancelled(console, name)
        }
        return true
    }

    /** Takes effect between two blocks; a job past that point (see [StoreJob.Running.stoppable]) goes on to its end. */
    fun cancel() = updateRunning { if (it.stoppable) it.copy(cancelling = true) else it }

    /** How the job on [console] ended, for the one who tells the user: it is given once. */
    internal fun taken(console: Console): StoreJob? {
        val ended = _state.value?.takeIf { it !is StoreJob.Running && it.console.id == console.id }
        return if (ended != null && _state.compareAndSet(ended, null)) ended else untold.remove(console.id)
    }

    private fun updateRunning(change: (StoreJob.Running) -> StoreJob.Running) {
        while (true) {
            val running = _state.value as? StoreJob.Running ?: return
            if (_state.compareAndSet(running, change(running))) return
        }
    }

    private companion object {
        const val ON_ITS_WAY_MS = 2 * 3_600_000L
    }

    private inner class Control(private val console: Console, private val active: () -> Boolean) : JobControl {
        private val samples = ArrayDeque<Pair<Long, Long>>()
        private var shown = 0L

        override fun check() {
            if (!active() || (_state.value as? StoreJob.Running)?.cancelling == true) throw StoreCancelled()
        }

        override fun isStill(sure: Boolean) = runBlocking { isStill(console, sure) }

        override fun at(stage: Stage, done: Long, total: Long, stoppable: Boolean) {
            val time = now()
            val fresh = (_state.value as? StoreJob.Running)?.stage != stage
            if (fresh) samples.clear()
            // Told a few times a second, not on every block; the speed is the last three seconds'.
            if (!fresh && done < total && time - shown < 200) return
            shown = time
            samples.addLast(time to done)
            while (samples.size > 2 && time - samples.first().first > 3_000) samples.removeFirst()
            val (since, from) = samples.first()
            val speed = if (time - since >= 500) (done - from) * 1_000 / (time - since) else 0
            updateRunning { it.copy(stage = stage, doneBytes = done, totalBytes = maxOf(total, 0), bytesPerSecond = maxOf(speed, 0), stoppable = stoppable, replaced = it.replaced || stage == Stage.Replacing) }
        }
    }
}
