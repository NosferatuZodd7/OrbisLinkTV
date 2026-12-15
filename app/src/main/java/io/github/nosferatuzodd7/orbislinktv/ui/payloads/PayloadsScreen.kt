package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import androidx.tv.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.MonoFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel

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
 * The payloads already on the console, as cards grouped by the folder they sit in. OK on a card opens a dialog with the
 * whole description and the actions that payload has: Run (when a loader takes it) and Start-at-boot (when its folder
 * can). Nothing runs on its own: both actions arm a confirmation whose focus starts on Cancel. Back closes the dialog
 * and puts the focus back on its card. D-pad navigable; pt-PT and en.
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
    // Here, not in the list: the list leaves the screen while a confirmation is up, and the focus must find its card after.
    var open by remember { mutableStateOf<PayloadItem?>(null) }
    var returnTo by remember { mutableStateOf<String?>(null) }
    val close = { returnTo = open?.path; open = null }
    // Kept while a confirmation hides the list: back, it is still scrolled to the card the focus returns to.
    val listState = rememberLazyListState()
    // A reload (after a boot change) keeps the list on screen until it is read: the focused card keeps the focus. Its cards
    // are stale meanwhile (the old Start at boot), so OK on one does nothing until the new list is in.
    val lastReady = remember { arrayOfNulls<PayloadsState.Ready>(1) }
    val shown = when (state) {
        is PayloadsState.Ready -> state.also { lastReady[0] = it }
        PayloadsState.Loading -> lastReady[0] ?: state
        PayloadsState.Error -> state.also { lastReady[0] = null }
    }
    // Back cancels a confirmation first, then closes the dialog, then leaves the screen.
    BackHandler(enabled = pending != null, onBack = onCancel)
    BackHandler(enabled = open != null, onBack = close)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            Text(stringResource(R.string.payloads_title, consoleName), style = MaterialTheme.typography.headlineMedium)
            message?.let { Text(it.text(), color = it.color()) }

            if (pending != null) {
                ConfirmBlock(pending, onConfirm, onCancel)
                return@Column
            }

            when (shown) {
                // Every state keeps a focused control: with none, focus falls to the tab row, which opens that tab.
                is PayloadsState.Loading -> {
                    Text(stringResource(R.string.payloads_loading))
                    FocusedButton(onDone, stringResource(R.string.payloads_back), shown)
                }
                is PayloadsState.Error -> {
                    Text(stringResource(R.string.payloads_error), color = MaterialTheme.colorScheme.error)
                    FocusedButton(onRefresh, stringResource(R.string.payloads_retry), shown)
                }
                is PayloadsState.Ready -> ReadyList(shown, listState, returnTo, onOpen = { if (state is PayloadsState.Ready) open = it }, onFocusReturned = { returnTo = null }, onDone)
            }
        }
        open?.let { item ->
            PayloadDialog(
                item,
                onExecute = { close(); onExecute(item) },
                onBoot = { close(); onBoot(item, !item.onBoot) },
                onCancel = close,
            )
        }
    }
}

@Composable
private fun ReadyList(
    state: PayloadsState.Ready,
    listState: LazyListState,
    returnTo: String?,
    onOpen: (PayloadItem) -> Unit,
    onFocusReturned: () -> Unit,
    onDone: () -> Unit,
) {
    val firstAction = remember { FocusRequester() }
    // Open with focus on the first card, or on Back when the list is empty.
    LaunchedEffect(state.items.isEmpty()) { if (returnTo == null) firstAction.requestFocus() }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall

    Text(
        if (state.activator == Activator.UNKNOWN) stringResource(R.string.payloads_activator_unknown)
        else stringResource(R.string.payloads_activator, state.activator.label),
        style = small,
        color = dim,
    )
    if (state.unreachableFolders.isNotEmpty()) {
        Text(stringResource(R.string.payloads_unreachable, state.unreachableFolders.joinToString(", ")), style = small, color = dim)
    }
    if (state.items.isEmpty()) {
        Text(stringResource(R.string.payloads_empty))
        if (state.searchedFolders.isNotEmpty()) {
            val missing = state.missingFolders.toSet()
            val folders = state.searchedFolders.map { if (it in missing) stringResource(R.string.payloads_folder_missing, it) else it }
            Text(stringResource(R.string.payloads_searched, folders.joinToString(", ")), color = dim)
        }
        OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(firstAction)) { Text(stringResource(R.string.payloads_back)) }
        return
    }
    // Each card spans 4 of the 12 columns: three a row at every interface size.
    val columns = 3
    val first = state.items.first().path
    // Room above and below for a focused card's growth.
    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        // Grouped by the folder they sit in, which decides both actions: its loader rules and how it starts at boot.
        state.items.groupBy { it.folderId }.forEach { (folderId, items) ->
            item(key = folderId) { FolderHeading(folderId) }
            items(items.chunked(columns), key = { it.first().path }) { row ->
                // The first row, under the first folder's heading: back on it, the heading is shown again.
                Row((if (row.first().path == first) Modifier.showsPageTop(listState) else Modifier).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                    row.forEach { item ->
                        val own = remember { FocusRequester() }
                        val focus = if (item.path == first) firstAction else own
                        LaunchedEffect(returnTo) { if (returnTo == item.path) { focus.requestFocus(); onFocusReturned() } }
                        PayloadCard(item, { onOpen(item) }, Modifier.weight(1f).fillMaxHeight().focusRequester(focus))
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The folder's path on the console, as a quiet heading over its cards. */
@Composable
private fun FolderHeading(folderId: String) {
    val path = (PayloadLayout.folders(PayloadLayout.Kind.PS5) + PayloadLayout.folders(PayloadLayout.Kind.PS4))
        .firstOrNull { it.id == folderId }?.path ?: folderId
    Text(path, Modifier.padding(top = Spacing.Small), style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFamily), color = OrbisTheme.colors.textMuted)
}

/**
 * A payload as a card: name, two lines of description and what it can do. One that starts at boot says so with a power
 * icon; only the focus has a ring.
 */
@Composable
private fun PayloadCard(item: PayloadItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    OrbisCard(onClick, modifier.heightIn(min = FocusTargetHeight)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(heading(item), style = type.titleSmall, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.description.ifEmpty { stringResource(R.string.payloads_no_description) },
                style = type.bodySmall,
                color = colors.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val tags = listOfNotNull(
                item.port?.let { "${stringResource(R.string.payloads_run)} $it" },
                when {
                    item.bootMechanism == AutoStart.NONE -> null
                    item.onBoot -> stringResource(R.string.payloads_on_boot)
                    else -> stringResource(R.string.payloads_boot_on)
                },
            )
            if (tags.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                val tone = when {
                    item.critical -> colors.warn
                    item.onBoot -> colors.text
                    else -> colors.textMuted
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.onBoot) Icon(OrbisIcons.Power, contentDescription = null, Modifier.padding(end = 6.dp).size(16.dp), tint = tone)
                    Text(tags.joinToString("  ·  "), style = type.labelMedium, color = tone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun heading(item: PayloadItem) =
    if (item.version.isEmpty()) item.name else "${item.name} · ${stringResource(R.string.payloads_version, item.version)}"

/**
 * One payload in full: its name, whole description, warnings and exactly the actions the card stands for, then Cancel.
 * The focus stays inside until it closes; the first button has it.
 */
@Composable
private fun PayloadDialog(item: PayloadItem, onExecute: () -> Unit, onBoot: () -> Unit, onCancel: () -> Unit) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(item) { firstFocus.requestFocus() }
    Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 560.dp)
                .panel(colors, MaterialTheme.shapes.large, raised = true)
                .padding(Spacing.XLarge)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .testTag(PAYLOAD_DIALOG_TAG),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            Text(heading(item), style = type.headlineSmall, color = colors.text)
            Text(item.description.ifEmpty { stringResource(R.string.payloads_no_description) }, style = type.bodyMedium, color = colors.textMuted)
            if (item.critical) Text(stringResource(R.string.payloads_critical), style = type.bodySmall, color = MaterialTheme.colorScheme.error)
            if (!item.sendable && PayloadLayout.lowerExtension(item.name) in LOADER_FILES) {
                Text(stringResource(R.string.payloads_no_loader), style = type.bodySmall, color = colors.textMuted)
            }
            Row(Modifier.padding(top = Spacing.Small), horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                // The first button there is takes the focus: Run, else the boot switch, else Cancel.
                val firstButton = when { item.sendable -> 0; item.bootMechanism != AutoStart.NONE -> 1; else -> 2 }
                val firstOnce = { i: Int -> if (i == firstButton) Modifier.focusRequester(firstFocus) else Modifier }
                if (item.sendable) {
                    OrbisButton(onClick = onExecute, modifier = firstOnce(0), compact = true) { Text(stringResource(R.string.payloads_run)) }
                }
                if (item.bootMechanism != AutoStart.NONE) {
                    OrbisButton(onClick = onBoot, modifier = firstOnce(1), compact = true) {
                        Text(stringResource(if (item.onBoot) R.string.payloads_boot_off else R.string.payloads_boot_on))
                    }
                }
                OrbisButton(onClick = onCancel, modifier = firstOnce(2), compact = true) { Text(stringResource(R.string.payloads_cancel)) }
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

const val PAYLOAD_DIALOG_TAG = "payload_dialog"
