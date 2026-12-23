// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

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

/** The Store's job under way, or how the last one ended, until [StoreJobs.dismiss]. [name]: what the job is about. */
sealed interface StoreJob {
    val name: String

    data class Running(
        override val name: String,
        val stage: Stage = Stage.Checking,
        val doneBytes: Long = 0,
        val totalBytes: Long = 0,
        val bytesPerSecond: Long = 0,
        val cancelling: Boolean = false,
        /** False past the point where cancelling still stops anything. */
        val stoppable: Boolean = stage != Stage.Removing,
    ) : StoreJob

    data class Done(override val name: String, val outcome: StoreOutcome) : StoreJob
    data class Failed(override val name: String, val error: StoreException) : StoreJob
    data class Cancelled(override val name: String) : StoreJob
}

/**
 * One Store job at a time, from one of these for the whole app: a console's FTP server does not take kindly to two, and neither does its Downloads list. The
 * work is blocking and runs on [io]; when [scope] ends the job is cancelled like by the user, cleaning up after itself.
 */
class StoreJobs(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val reading = ConcurrentHashMap<String, MutableSet<String>>()

    /** The staged packages the installer of the console [id] may still be reading, for as long as the app runs. */
    internal fun reading(id: String): MutableSet<String> = reading.getOrPut(id) { ConcurrentHashMap.newKeySet() }

    private val _state = MutableStateFlow<StoreJob?>(null)
    val state: StateFlow<StoreJob?> = _state.asStateFlow()

    /** False, and nothing done, while another job runs. */
    internal fun start(name: String, stage: Stage = Stage.Checking, work: (JobControl) -> StoreOutcome): Boolean {
        while (true) {
            val current = _state.value
            if (current is StoreJob.Running) return false
            if (_state.compareAndSet(current, StoreJob.Running(name, stage))) break
        }
        scope.launch(io) {
            _state.value = try {
                StoreJob.Done(name, work(Control { isActive }))
            } catch (_: StoreCancelled) {
                StoreJob.Cancelled(name)
            } catch (e: StoreException) {
                StoreJob.Failed(name, e)
            }
        }.invokeOnCompletion { end ->
            // Never left running: the scope ended before the work began, or the work broke in a way nobody foresaw.
            if (end != null) _state.value = StoreJob.Cancelled(name)
        }
        return true
    }

    /** Takes effect between two blocks; a job past that point (see [StoreJob.Running.stoppable]) goes on to its end. */
    fun cancel() = updateRunning { if (it.stoppable) it.copy(cancelling = true) else it }

    fun dismiss() {
        val ended = _state.value
        if (ended !is StoreJob.Running) _state.compareAndSet(ended, null)
    }

    private fun updateRunning(change: (StoreJob.Running) -> StoreJob.Running) {
        while (true) {
            val running = _state.value as? StoreJob.Running ?: return
            if (_state.compareAndSet(running, change(running))) return
        }
    }

    private inner class Control(private val active: () -> Boolean) : JobControl {
        private val samples = ArrayDeque<Pair<Long, Long>>()
        private var shown = 0L

        override fun check() {
            if (!active() || (_state.value as? StoreJob.Running)?.cancelling == true) throw StoreCancelled()
        }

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
            updateRunning { it.copy(stage = stage, doneBytes = done, totalBytes = maxOf(total, 0), bytesPerSecond = maxOf(speed, 0), stoppable = stoppable) }
        }
    }
}
