// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ToneText
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import io.github.nosferatuzodd7.orbislinktv.updater.Downloaded
import io.github.nosferatuzodd7.orbislinktv.updater.Failure
import io.github.nosferatuzodd7.orbislinktv.updater.InstallState
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateException
import io.github.nosferatuzodd7.orbislinktv.updater.UpdateOffer
import io.github.nosferatuzodd7.orbislinktv.updates.Updates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Found(val version: String) : UpdateStatus
    data object Downloading : UpdateStatus
    data object Verifying : UpdateStatus
    /** Verified and ready, but Android does not let this app install yet. */
    data object NeedsPermission : UpdateStatus
    data object WaitingForUser : UpdateStatus
    /** [failure] null: Android's installer refused or the user cancelled its confirmation. */
    data class Failed(val failure: Failure?) : UpdateStatus

    val isBusy get() = this == Checking || this == Downloading || this == Verifying
}

data class UpdatesUiState(val enabled: Boolean, val channel: Channel, val status: UpdateStatus = UpdateStatus.Idle)

/** Check, download, verify and install, each only when the user presses the button for it. No background checks. */
class UpdatesViewModel(
    private val updates: Updates,
    initialChannel: Channel,
    private val saveChannel: (Channel) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(UpdatesUiState(updates.enabled, initialChannel))
    val state: StateFlow<UpdatesUiState> = _state.asStateFlow()

    private var offer: UpdateOffer? = null
    private var verified: Downloaded? = null
    private var installing = false

    init {
        viewModelScope.launch {
            // The installer's state is process-wide: only answers to an install started here count.
            updates.installState.collect { answer ->
                if (installing && answer is InstallState.Failed) {
                    installing = false
                    set(UpdateStatus.Failed(null))
                }
            }
        }
    }

    private fun set(status: UpdateStatus) = _state.update { it.copy(status = status) }

    fun toggleChannel() {
        val s = _state.value
        if (!s.enabled || s.status.isBusy) return
        val channel = if (s.channel == Channel.STABLE) Channel.BETA else Channel.STABLE
        saveChannel(channel)
        offer = null
        verified = null
        _state.value = s.copy(channel = channel, status = UpdateStatus.Idle)
    }

    fun check() {
        val s = _state.value
        if (!s.enabled || s.status.isBusy) return
        set(UpdateStatus.Checking)
        step {
            val found = withContext(io) { updates.check(s.channel) }
            offer = found
            verified = null
            set(found?.let { UpdateStatus.Found(it.version.toString()) } ?: UpdateStatus.UpToDate)
        }
    }

    /** "Download and install" on an offer, or "Install" once Android allows it. */
    fun install() {
        val status = _state.value.status
        val ready = verified
        if (status == UpdateStatus.NeedsPermission && ready != null) return installVerified(ready)
        val offer = offer
        if (status !is UpdateStatus.Found || offer == null) return
        set(UpdateStatus.Downloading)
        step {
            val downloaded = withContext(io) { updates.prepare(offer) { set(UpdateStatus.Verifying) } }
            verified = downloaded
            installVerified(downloaded)
        }
    }

    private fun installVerified(apk: Downloaded) {
        if (!updates.canInstall()) return set(UpdateStatus.NeedsPermission)
        step {
            installing = true
            withContext(io) { updates.install(apk) }
            set(UpdateStatus.WaitingForUser)
        }
    }

    private fun step(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                installing = false
                set(UpdateStatus.Failed(e.failure))
            } catch (e: Exception) { // the installer's own errors, or I/O the downloader did not classify
                set(UpdateStatus.Failed(if (installing) null else Failure.NETWORK))
                installing = false
            }
        }
    }
}

@StringRes
internal fun Failure.labelRes(): Int = when (this) {
    Failure.DISABLED -> R.string.update_failure_disabled
    Failure.NETWORK -> R.string.update_failure_network
    Failure.FEED_UNREADABLE -> R.string.update_failure_feed
    Failure.MANIFEST_UNREADABLE -> R.string.update_failure_manifest
    Failure.HOST_NOT_ALLOWED -> R.string.update_failure_host
    Failure.TOO_LARGE -> R.string.update_failure_too_large
    Failure.NO_HASH -> R.string.update_failure_no_hash
    Failure.HASH_SOURCES_DISAGREE -> R.string.update_failure_hashes_disagree
    Failure.HASH_MISMATCH -> R.string.update_failure_hash
    Failure.SIZE_MISMATCH -> R.string.update_failure_size
    Failure.MANIFEST_MISMATCH -> R.string.update_failure_manifest_mismatch
    Failure.UNREADABLE_APK -> R.string.update_failure_unreadable_apk
    Failure.PACKAGE_MISMATCH -> R.string.update_failure_package
    Failure.CERTIFICATE_MISMATCH -> R.string.update_failure_certificate
    Failure.VERSION_MISMATCH -> R.string.update_failure_version
    Failure.NOT_NEWER -> R.string.update_failure_not_newer
}

@Composable
fun UpdatesScreen(viewModel: UpdatesViewModel, updates: Updates) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        PageTitle(stringResource(R.string.updates_title), Sign.Settings)
        if (!state.enabled) {
            // Nothing to press: a debug or locally built release cannot be updated by the official releases.
            Text(stringResource(R.string.updates_disabled))
            return@Column
        }
        val channelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { channelFocus.requestFocus() }
        val channel = stringResource(if (state.channel == Channel.STABLE) R.string.updates_channel_stable else R.string.updates_channel_beta)
        OrbisButton(onClick = viewModel::toggleChannel, modifier = Modifier.focusRequester(channelFocus)) {
            Text(stringResource(R.string.updates_channel, channel))
        }
        // The install button goes away once pressed: focus moves to Check instead of falling to the tab row.
        val checkFocus = remember { FocusRequester() }
        val installing = state.status.let {
            it == UpdateStatus.Downloading || it == UpdateStatus.Verifying || it == UpdateStatus.WaitingForUser || it is UpdateStatus.Failed
        }
        LaunchedEffect(installing) { if (installing) checkFocus.requestFocus() }
        OrbisButton(onClick = viewModel::check, modifier = Modifier.focusRequester(checkFocus)) { Text(stringResource(R.string.updates_check)) }
        when (val status = state.status) {
            UpdateStatus.Idle -> Unit
            UpdateStatus.Checking -> Text(stringResource(R.string.updates_checking))
            UpdateStatus.UpToDate -> Text(stringResource(R.string.updates_up_to_date))
            is UpdateStatus.Found -> {
                Text(stringResource(R.string.updates_found, status.version))
                OrbisButton(onClick = viewModel::install, main = true) { Text(stringResource(R.string.updates_install)) }
            }
            UpdateStatus.Downloading -> Text(stringResource(R.string.updates_downloading))
            UpdateStatus.Verifying -> Text(stringResource(R.string.updates_verifying))
            UpdateStatus.NeedsPermission -> {
                Text(stringResource(R.string.updates_needs_permission))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                    OrbisButton(onClick = { context.startActivity(updates.unknownSourcesSettings()) }) {
                        Text(stringResource(R.string.updates_open_settings))
                    }
                    OrbisButton(onClick = viewModel::install, main = true) { Text(stringResource(R.string.updates_install_now)) }
                }
            }
            UpdateStatus.WaitingForUser -> Text(stringResource(R.string.updates_waiting))
            is UpdateStatus.Failed -> {
                ToneText(stringResource(status.failure?.labelRes() ?: R.string.updates_install_failed), OrbisTheme.colors.error)
                Text(stringResource(R.string.updates_nothing_installed))
            }
        }
    }
}
