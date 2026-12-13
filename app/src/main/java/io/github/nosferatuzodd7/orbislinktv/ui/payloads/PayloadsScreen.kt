package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadItem
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.Activator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadLayout.AutoStart
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadOutcome
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PayloadsState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PendingAction
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.MonoFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.glass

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
    // Back cancels a confirmation first, then closes the dialog, then leaves the screen.
    BackHandler(enabled = pending != null, onBack = onCancel)
    BackHandler(enabled = open != null, onBack = close)

    Box(Modifier.fillMaxSize()) {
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
                is PayloadsState.Ready -> ReadyList(state, returnTo, onOpen = { open = it }, onFocusReturned = { returnTo = null }, onDone)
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
    // As About's credits: three a row at the smallest interface size, two otherwise.
    val columns = if (OrbisTheme.uiSize == UiSize.Small) 3 else 2
    val first = state.items.first().path
    // Room above and below for a focused card's growth.
    LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        // Grouped by the folder they sit in, which decides both actions: its loader rules and how it starts at boot.
        state.items.groupBy { it.folderId }.forEach { (folderId, items) ->
            item(key = folderId) { FolderHeading(folderId) }
            items(items.chunked(columns), key = { it.first().path }) { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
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

/** The folder's path on the console, small and brass like About's section eyebrows. */
@Composable
private fun FolderHeading(folderId: String) {
    val path = (PayloadLayout.folders(PayloadLayout.Kind.PS5) + PayloadLayout.folders(PayloadLayout.Kind.PS4))
        .firstOrNull { it.id == folderId }?.path ?: folderId
    Text(path, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFamily, letterSpacing = 1.sp), color = OrbisTheme.colors.brass)
}

/** A payload as a glass card, like About's credit cards: name, two lines of description and what it can do. */
@Composable
private fun PayloadCard(item: PayloadItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            contentColor = colors.text,
            focusedContentColor = colors.text,
            pressedContentColor = colors.text,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(FocusBorderWidth, colors.brass))),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(colors.brass.copy(alpha = 0.25f), 8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Column(Modifier.fillMaxSize().glass(colors, shape).padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(heading(item), style = type.titleSmall, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.description.ifEmpty { stringResource(R.string.payloads_no_description) },
                style = type.bodySmall,
                color = colors.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val tags = listOfNotNull(
                item.port?.let { "${stringResource(R.string.payloads_run)} · $it" },
                when {
                    item.bootMechanism == AutoStart.NONE -> null
                    item.onBoot -> stringResource(R.string.payloads_on_boot)
                    else -> stringResource(R.string.payloads_boot_on)
                },
            )
            if (tags.isNotEmpty()) {
                Text(
                    tags.joinToString("  ·  "),
                    Modifier.padding(top = 4.dp),
                    style = type.labelMedium.copy(fontFamily = MonoFamily, fontWeight = FontWeight.Normal),
                    color = if (item.critical) colors.warn else colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 600.dp)
                .background(colors.panel, MaterialTheme.shapes.large)
                .border(1.dp, colors.brass.copy(alpha = 0.45f), MaterialTheme.shapes.large)
                .padding(Spacing.Large)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .testTag(PAYLOAD_DIALOG_TAG),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            Text(heading(item), style = type.titleMedium, color = colors.ink)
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
