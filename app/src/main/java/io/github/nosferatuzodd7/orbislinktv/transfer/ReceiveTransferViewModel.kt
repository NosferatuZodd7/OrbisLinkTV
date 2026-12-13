// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.transfer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer.RegistrationReceiver
import io.github.nosferatuzodd7.orbislinktv.remoteplay.transfer.TvReceiver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The transfer-receive screen state (REGISTRATION_TRANSFER.md §6.1). Step 1 carries no payload-derived text (§10.2). */
sealed interface ReceiveState {
    data object Opening : ReceiveState

    /** The window is open: show the TV name, address, port and the window countdown while waiting (§6.1 step 1). No SAS yet. */
    data class Waiting(val addresses: List<String>, val port: Int, val tvName: String, val deadlineMillis: Long) : ReceiveState

    /** After TV_REVEAL: show the SAS and ask the user to type it on the PC (§6.1 step 4). */
    data class ShowSas(val sas: String, val pcName: String) : ReceiveState

    /** Step 1: the on-screen keypad for the confirmation code; only the SAS and pc_name, never payload text. */
    data class EnterCode(val sas: String, val pcName: String, val triesLeft: Int, val lastWrong: Boolean) : ReceiveState

    /** Step 2, after the code matched: the console and account names, Cancelar focused (§6.1 step 6). */
    data class Confirm(
        val consoleLabel: String,
        val accountName: String,
        val pcName: String,
        val replacesNickname: String?,
        val sas: String,
    ) : ReceiveState

    data class Done(val outcome: Outcome) : ReceiveState

    enum class Outcome { Saved, Declined, TimedOut, Failed }
}

/**
 * Drives the two-step dialog by being the [TvReceiver.Ui]: the receiver runs on IO and blocks in
 * [confirmationCode] / [saveDecision] until the user answers through [submitCode] / [save] / [cancel]. One 60 s
 * limit covers both steps (§6.3). Nothing from the session is logged (§9).
 */
class ReceiveTransferViewModel(
    private val sessionFactory: () -> RegistrationReceiver.Session,
    private val store: TvReceiver.Store,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel(), TvReceiver.Ui {
    private val _state = MutableStateFlow<ReceiveState>(ReceiveState.Opening)
    val state: StateFlow<ReceiveState> = _state.asStateFlow()

    private val codeQueue = LinkedBlockingQueue<CodeOp>()
    private val saveQueue = LinkedBlockingQueue<Boolean>()
    private var sas = ""
    private var pcName = ""
    private var lastTries: Int? = null
    private var dialogDeadline = Long.MAX_VALUE
    @Volatile private var session: RegistrationReceiver.Session? = null
    @Volatile private var cancelled = false

    // Set when the receiver reports the peer aborted or disconnected mid-dialog (§6.1 step 7): the open step declines.
    @Volatile private var aborted = false

    private sealed interface CodeOp {
        data class Submit(val code: String) : CodeOp
        data object Cancel : CodeOp
    }

    private var started = false

    /** Opens the window once per view model: a recreated screen calls this again and must not open a second one. */
    fun start() {
        if (started) return
        started = true
        viewModelScope.launch {
            val opened = withContext(io) {
                runCatching { sessionFactory() }.getOrNull()?.also {
                    session = it
                    if (cleared) it.close() // the screen was left while the window opened: never leave it announcing
                }
            } ?: run {
                _state.value = ReceiveState.Done(ReceiveState.Outcome.Failed)
                return@launch
            }
            if (cancelled) {
                opened.close()
                _state.value = ReceiveState.Done(ReceiveState.Outcome.Declined)
                return@launch
            }
            _state.value = ReceiveState.Waiting(opened.addresses, opened.port, opened.tvName, opened.deadlineMillis)
            val result = withContext(io) { runCatching { opened.awaitAndRun(this@ReceiveTransferViewModel, store) }.getOrNull() }
            // Cancelar while waiting closes the window, which reads as "no PC came": say declined, not "time ran out".
            _state.value = ReceiveState.Done(if (result == null && cancelled) ReceiveState.Outcome.Declined else outcomeOf(result))
        }
    }

    // TvReceiver.Ui (called on the IO thread).
    override fun onReady(sas: String, pcName: String) {
        this.sas = sas
        this.pcName = pcName
        _state.value = ReceiveState.ShowSas(sas, pcName)
    }

    override fun confirmationCode(triesLeft: Int): String? {
        if (cancelled || aborted) return null // the session is over: never block, never accept a late code
        if (dialogDeadline == Long.MAX_VALUE) dialogDeadline = clock() + DIALOG_MILLIS // the dialog opens on the first ask
        val wrong = lastTries?.let { triesLeft < it } ?: false // a re-ask with fewer tries means the last code was wrong
        lastTries = triesLeft
        _state.value = ReceiveState.EnterCode(sas, pcName, triesLeft, wrong)
        val remaining = dialogDeadline - clock()
        if (remaining <= 0) return null
        return when (val op = codeQueue.poll(remaining, TimeUnit.MILLISECONDS)) {
            is CodeOp.Submit -> op.code
            else -> null // Cancel/abort or timeout -> declined
        }
    }

    override fun saveDecision(info: TvReceiver.SaveInfo): Boolean {
        if (cancelled || aborted) return false
        _state.value = ReceiveState.Confirm(info.consoleLabel, info.accountName, info.pcName, info.replacesNickname, sas)
        val remaining = dialogDeadline - clock()
        if (remaining <= 0) return false
        return saveQueue.poll(remaining, TimeUnit.MILLISECONDS) ?: false
    }

    /** The receiver saw the peer abort or disconnect with the dialog open: end the open step without saving (§6.1 step 7). */
    override fun dialogInterrupted() {
        aborted = true
        codeQueue.offer(CodeOp.Cancel)
        saveQueue.offer(false)
    }

    // UI actions (main thread).
    fun submitCode(code: String) { codeQueue.offer(CodeOp.Submit(code)) }

    fun save() { saveQueue.offer(true) }

    /**
     * Cancelar/Back. Before the dialog opens (Opening/Waiting/ShowSas) no verified answer is owed yet, so abort the
     * peer with ABORT cancelled and drop the socket, which unblocks a parked PC_HELLO/PC_SEALED read (§6.3; finding 1).
     * Once the dialog is open (EnterCode/Confirm) the PC has sent PC_SEALED and is owed a verified answer, so this is
     * a decline: the receiver sends TV_RESULT(declined) — an ABORT here would read as NoValidAnswer on the PC. Either
     * way the open ask returns (null/false) so it never blocks and never accepts a late answer.
     */
    fun cancel() {
        cancelled = true
        val inDialog = _state.value is ReceiveState.EnterCode || _state.value is ReceiveState.Confirm
        // Sends ABORT cancelled and closes the accepted socket: socket I/O, so off the main thread.
        if (!inDialog) session?.let { s -> viewModelScope.launch(io) { s.cancel() } }
        codeQueue.offer(CodeOp.Cancel) // wake an ask already blocked on the queue
        saveQueue.offer(false)
    }

    @Volatile private var cleared = false

    override fun onCleared() {
        cleared = true
        session?.close()
    }

    private fun outcomeOf(result: TvReceiver.Result?) = when (result) {
        null -> ReceiveState.Outcome.TimedOut
        TvReceiver.Result.SAVED -> ReceiveState.Outcome.Saved
        TvReceiver.Result.DECLINED -> ReceiveState.Outcome.Declined
        else -> ReceiveState.Outcome.Failed
    }

    companion object {
        const val DIALOG_MILLIS = 60_000L
    }
}
