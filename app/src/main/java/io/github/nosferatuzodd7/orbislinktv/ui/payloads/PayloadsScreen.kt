package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing

@Composable
fun PayloadsRoute(viewModel: PayloadsViewModel, consoleName: String, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val message by viewModel.message.collectAsState()
    PayloadsScreen(
        consoleName = consoleName,
        state = state,
        pending = pending,
        message = message,
        onExecute = viewModel::askExecute,
        onBoot = viewModel::askBoot,
        onConfirm = viewModel::confirm,
        onCancel = viewModel::cancel,
        onRefresh = viewModel::refresh,
        onDone = onDone,
    )
}

/**
 * The payloads already on the console, each with Run (when a loader takes it) and Start-at-boot (when its folder can).
 * Nothing runs on its own: both actions arm a confirmation whose focus starts on Cancel. D-pad navigable; pt-PT and en.
 */
@Composable
fun PayloadsScreen(
    consoleName: String,
    state: PayloadsState,
    pending: PendingAction?,
    message: PayloadOutcome?,
    onExecute: (PayloadItem) -> Unit,
    onBoot: (PayloadItem, Boolean) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onRefresh: () -> Unit,
    onDone: () -> Unit,
) {
    // Back cancels a confirmation first, then leaves the screen.
    BackHandler(enabled = pending != null, onBack = onCancel)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(R.string.payloads_title, consoleName), style = MaterialTheme.typography.headlineSmall)
        message?.let { Text(it.text(), color = it.color()) }

        if (pending != null) {
            ConfirmBlock(pending, onConfirm, onCancel)
            return@Column
        }

        when (state) {
            // Every state keeps a focused control: with none, focus falls to the tab row, which opens that tab.
            is PayloadsState.Loading -> {
                Text(stringResource(R.string.payloads_loading))
                FocusedButton(onDone, stringResource(R.string.payloads_back), state)
            }
            is PayloadsState.Error -> {
                Text(stringResource(R.string.payloads_error), color = MaterialTheme.colorScheme.error)
                FocusedButton(onRefresh, stringResource(R.string.payloads_retry), state)
            }
            is PayloadsState.Ready -> ReadyList(state, onExecute, onBoot, onDone)
        }
    }
}

@Composable
private fun ReadyList(
    state: PayloadsState.Ready,
    onExecute: (PayloadItem) -> Unit,
    onBoot: (PayloadItem, Boolean) -> Unit,
    onDone: () -> Unit,
) {
    val firstAction = remember { FocusRequester() }
    // Open with focus on the first row's first action, or on Back when the list is empty.
    LaunchedEffect(state.items.isEmpty()) { firstAction.requestFocus() }

    Text(
        if (state.activator == Activator.UNKNOWN) stringResource(R.string.payloads_activator_unknown)
        else stringResource(R.string.payloads_activator, state.activator.label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.unreachableFolders.isNotEmpty()) {
        Text(
            stringResource(R.string.payloads_unreachable, state.unreachableFolders.joinToString(", ")),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (state.items.isEmpty()) {
        Text(stringResource(R.string.payloads_empty))
        if (state.searchedFolders.isNotEmpty()) {
            val missing = state.missingFolders.toSet()
            val folders = state.searchedFolders.map { if (it in missing) stringResource(R.string.payloads_folder_missing, it) else it }
            Text(stringResource(R.string.payloads_searched, folders.joinToString(", ")), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(firstAction)) { Text(stringResource(R.string.payloads_back)) }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        itemsIndexed(state.items, key = { _, item -> item.path }) { index, item ->
            PayloadRow(item, if (index == 0) firstAction else null, onExecute, onBoot)
        }
    }
}

@Composable
private fun PayloadRow(
    item: PayloadItem,
    firstActionFocus: FocusRequester?,
    onExecute: (PayloadItem) -> Unit,
    onBoot: (PayloadItem, Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        val heading = if (item.version.isEmpty()) item.name else "${item.name} · ${stringResource(R.string.payloads_version, item.version)}"
        Text(heading, style = MaterialTheme.typography.titleMedium)
        Text(
            item.description.ifEmpty { stringResource(R.string.payloads_no_description) },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.critical) Text(stringResource(R.string.payloads_critical), color = MaterialTheme.colorScheme.error)
        if (!item.sendable && PayloadLayout.lowerExtension(item.name) in LOADER_FILES) {
            Text(stringResource(R.string.payloads_no_loader), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            var firstAssigned = false
            if (item.sendable) {
                firstAssigned = true
                OrbisButton(
                    onClick = { onExecute(item) },
                    modifier = if (firstActionFocus != null) Modifier.focusRequester(firstActionFocus) else Modifier,
                ) { Text(stringResource(R.string.payloads_run)) }
            }
            if (item.bootMechanism != AutoStart.NONE) {
                val label = if (item.onBoot) R.string.payloads_boot_off else R.string.payloads_boot_on
                OrbisButton(
                    onClick = { onBoot(item, !item.onBoot) },
                    modifier = if (firstActionFocus != null && !firstAssigned) Modifier.focusRequester(firstActionFocus) else Modifier,
                ) { Text(stringResource(label)) }
            }
        }
    }
}

/** The confirmation for a pending Run or Boot change, with Cancel focused (the safe option). */
@Composable
private fun ConfirmBlock(pending: PendingAction, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(pending) { cancelFocus.requestFocus() }
    val question = when (pending) {
        is PendingAction.Execute -> stringResource(R.string.payloads_confirm_run, pending.item.name)
        is PendingAction.Boot ->
            if (pending.on) stringResource(R.string.payloads_confirm_boot_on, pending.item.name)
            else stringResource(R.string.payloads_confirm_boot_off, pending.item.name)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
        Text(question)
        if (pending.item.critical) Text(stringResource(R.string.payloads_critical), color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) {
                Text(stringResource(R.string.payloads_cancel))
            }
            OrbisButton(onClick = onConfirm) { Text(stringResource(R.string.payloads_confirm)) }
        }
    }
}

@Composable
private fun PayloadOutcome.text(): String = when (this) {
    is PayloadOutcome.Executed -> stringResource(R.string.payloads_sent, name)
    is PayloadOutcome.ExecuteNotSupported ->
        port?.let { stringResource(R.string.payloads_not_supported, name, it) } ?: stringResource(R.string.payloads_no_loader)
    is PayloadOutcome.ExecuteFailed -> stringResource(R.string.payloads_run_failed, name)
    is PayloadOutcome.BootChanged ->
        if (on) stringResource(R.string.payloads_boot_changed_on, name) else stringResource(R.string.payloads_boot_changed_off, name)
    is PayloadOutcome.BootNotSupported -> stringResource(R.string.payloads_boot_not_supported)
    is PayloadOutcome.BootFailed -> stringResource(R.string.payloads_boot_failed, name)
}

@Composable
private fun PayloadOutcome.color() = when (this) {
    is PayloadOutcome.Executed, is PayloadOutcome.BootChanged -> MaterialTheme.colorScheme.onSurface
    else -> MaterialTheme.colorScheme.error
}

@Composable
private fun FocusedButton(onClick: () -> Unit, label: String, key: Any) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(key) { focus.requestFocus() }
    OrbisButton(onClick = onClick, modifier = Modifier.focusRequester(focus)) { Text(label) }
}

// The files some loader could run, so a missing Run button on one of them gets a reason.
private val LOADER_FILES = setOf(".elf", ".bin", ".self", ".lua", ".jar", ".js")
