package io.github.nosferatuzodd7.orbislinktv.ui.payloads

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copying
import io.github.nosferatuzodd7.orbislinktv.ui.theme.ChipGap
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ToneText
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalTextStyle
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
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.TextOverButtons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.theme.cautioned
import io.github.nosferatuzodd7.orbislinktv.ui.theme.largest
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.qrSize

@Composable
fun PayloadsRoute(viewModel: PayloadsViewModel, consoleName: String, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val message by viewModel.message.collectAsState()
    PayloadsScreen(
        consoleName = consoleName,
        ps5 = viewModel.ps5,
        knownPs4 = viewModel.knownPs4,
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
    /** The console's address when it is a PS5. */
    ps5: String? = null,
    /** Not one whose kind is only a guess: on that one, as on a PS5, an account activator is asked about in full. */
    knownPs4: Boolean = false,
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
            Column {
                PageTitle(stringResource(R.string.payloads_title, consoleName), Sign.Payloads, name = consoleName)
                // Here before there is a result: TalkBack says what changes in it, with the focus elsewhere.
                Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    message?.let { ToneText(it.text(ps5 != null), it.tone(), Modifier.padding(top = Spacing.Medium)) }
                }
            }

            if (pending != null) {
                ConfirmBlock(pending, knownPs4, (shown as? PayloadsState.Ready)?.activator, onConfirm, onCancel)
                return@Column
            }

            when (shown) {
                // Every state keeps a focused control: with none, focus falls to the tab row, which opens that tab.
                is PayloadsState.Loading -> {
                    Text(stringResource(R.string.payloads_loading))
                    FocusedButton(onDone, stringResource(R.string.payloads_back), shown)
                }
                is PayloadsState.Error -> {
                    ToneText(stringResource(R.string.payloads_error), OrbisTheme.colors.error)
                    FocusedButton(onRefresh, stringResource(R.string.payloads_retry), shown, main = true)
                }
                is PayloadsState.Ready -> ReadyList(shown, listState, returnTo, onOpen = { if (state is PayloadsState.Ready) open = it }, onFocusReturned = { returnTo = null }, onDone)
            }
        }
        open?.let { item ->
            PayloadDialog(
                item,
                ps5,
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
            item(key = folderId) { FolderHeading(folderId, leftNote(items.first(), state.activator)) }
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

/** That another jailbreak than the one that runs, [running], reads [item]'s folder; null when it is not so. */
@Composable
private fun leftNote(item: PayloadItem, running: Activator?): String? = item.leftOf?.let {
    stringResource(if (item.bootMechanism == AutoStart.NONE) R.string.payloads_left_folder else R.string.payloads_left_switches, running?.label.orEmpty(), it)
}

/** The folder's path on the console, as a quiet heading over its cards, with [note] under it. */
@Composable
private fun FolderHeading(folderId: String, note: String?) {
    val path = (PayloadLayout.folders(PayloadLayout.Kind.PS5) + PayloadLayout.folders(PayloadLayout.Kind.PS4))
        .firstOrNull { it.id == folderId }?.path ?: folderId
    Column(Modifier.padding(top = Spacing.Small)) {
        Text(path, style = MaterialTheme.typography.labelMedium.mono(), color = OrbisTheme.colors.textMuted)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted) }
    }
}

/**
 * A payload as a card: name, two lines of description and what it can do. One that starts at boot says so with a power
 * icon; only the focus has a ring.
 */
@Composable
private fun PayloadCard(item: PayloadItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OrbisTheme.colors
    InfoCard(
        title = heading(item),
        description = item.description.ifEmpty { stringResource(R.string.payloads_no_description) },
        tags = listOfNotNull(
            item.port?.let { "${stringResource(R.string.payloads_run)} $it" },
            when {
                item.bootMechanism == AutoStart.NONE -> null
                item.onBoot -> item.leftOf?.let { stringResource(R.string.payloads_on_boot_left, it) } ?: stringResource(R.string.payloads_on_boot)
                else -> stringResource(R.string.payloads_boot_on)
            },
        ),
        tone = when {
            item.critical -> colors.warn
            item.onBoot -> colors.text
            else -> colors.textMuted
        },
        icon = if (item.onBoot) OrbisIcons.Power else null,
        onClick = onClick,
        modifier = modifier,
        tagLines = if (item.leftOf == null) 1 else 2, // cut before the other jailbreak's name, it would say that it starts by itself
        file = true,
        copied = item.port?.toString().orEmpty(),
    )
}

/**
 * The Payloads page's card, shared with the Store's: a title, two lines of description and, at the bottom, its tags in
 * [tone] after an optional [icon]; only the focus has a ring.
 */
@Composable
internal fun InfoCard(title: String, description: String, tags: List<String>, tone: Color, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, tagLines: Int = 1, file: Boolean = false, copied: String = "", lead: (@Composable () -> Unit)? = null) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    OrbisCard(onClick, modifier.heightIn(min = FocusTargetHeight)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                lead?.invoke()
                Column {
                    Text(title, style = type.titleSmall.let { if (file) it.copied() else it }, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(description, style = type.bodySmall, color = colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (tags.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) Icon(OrbisIcons.themed(icon), contentDescription = null, Modifier.padding(end = 6.dp).size(16.dp), tint = tone)
                    Text(type.labelMedium.copying(tags.joinToString("  ·  "), copied), style = type.labelMedium, color = tone, maxLines = tagLines, overflow = TextOverflow.Ellipsis)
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
 * The focus stays inside until it closes; the first button has it. A payload with an official page also has View on
 * phone, which shows that page as a QR code in place of the dialog; Close or Back puts the dialog and its focus back.
 */
@Composable
private fun PayloadDialog(item: PayloadItem, ps5: String?, onExecute: () -> Unit, onBoot: () -> Unit, onCancel: () -> Unit) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(item) { firstFocus.requestFocus() }
    val qr = payloadPageQr(item.source)
    val qrButton = remember { FocusRequester() }
    // null until View on phone is first pressed, so closing the QR, not opening the dialog, sends the focus to it.
    var qrShown by remember(item) { mutableStateOf<Boolean?>(null) }
    BackHandler(enabled = qrShown == true) { qrShown = false }
    LaunchedEffect(qrShown) { if (qrShown == false) qrButton.requestFocus() }
    val veil = colors.background.copy(alpha = 0.72f)
    // Past the page's margins in a theme: on its lit backdrop the veil's edges would show.
    val dark = if (colors.own) Modifier.background(veil) else Modifier.drawBehind { drawRect(veil, Offset(-size.width, -size.height), size * 3f) }
    Box(Modifier.fillMaxSize().then(dark), contentAlignment = Alignment.Center) {
        if (qr != null && qrShown == true) {
            PayloadQrPanel(item, qr, onClose = { qrShown = false })
            return@Box
        }
        Column(
            Modifier.widthIn(max = if (largest()) 720.dp else 560.dp)
                .panel(colors, MaterialTheme.shapes.large, raised = true).cautioned(item.critical)
                .padding(Spacing.XLarge)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .testTag(PAYLOAD_DIALOG_TAG),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            Text(type.headlineSmall.asTitle().copying(heading(item), item.name), style = type.headlineSmall.asTitle(), color = colors.text)
            // Laid out after the rest: were there no room for all of it, the warnings and the buttons still have theirs.
            Text(item.description.ifEmpty { stringResource(R.string.payloads_no_description) }, Modifier.weight(1f, fill = false), style = type.bodyMedium, color = colors.textMuted, overflow = TextOverflow.Ellipsis)
            if (item.critical) ToneText(stringResource(R.string.payloads_critical), colors.error, style = type.bodySmall)
            if (!item.sendable && PayloadLayout.lowerExtension(item.name) in LOADER_FILES) {
                Text(stringResource(R.string.payloads_no_loader), style = type.bodySmall, color = colors.textMuted)
            }
            if (item.folderId == PayloadLayout.PAYLOAD_MANAGER && item.bootMechanism == AutoStart.NONE && ps5 != null) {
                Text(stringResource(R.string.payloads_boot_elsewhere, ps5), style = type.bodySmall, color = colors.textMuted)
            }
            if (item.folderId == PayloadLayout.ONIONHEN_PLUGINS) Text(stringResource(R.string.payloads_boot_onionhen_plugins), style = type.bodySmall, color = colors.textMuted)
            FlowRow(Modifier.padding(top = Spacing.Small), horizontalArrangement = Arrangement.spacedBy(ChipGap), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                // The first button there is takes the focus: Run, else the boot switch, else Cancel.
                val firstButton = when { item.sendable -> 0; item.bootMechanism != AutoStart.NONE -> 1; else -> 2 }
                val firstOnce = { i: Int -> if (i == firstButton) Modifier.focusRequester(firstFocus) else Modifier }
                if (item.sendable) {
                    OrbisButton(onClick = onExecute, modifier = firstOnce(0), main = true, compact = true) { Text(stringResource(R.string.payloads_run)) }
                }
                if (item.bootMechanism != AutoStart.NONE) {
                    OrbisButton(onClick = onBoot, modifier = firstOnce(1), compact = true) {
                        Text(stringResource(if (item.onBoot) R.string.payloads_boot_off else R.string.payloads_boot_on))
                    }
                }
                if (qr != null) {
                    OrbisButton(onClick = { qrShown = true }, modifier = Modifier.focusRequester(qrButton), compact = true) {
                        Text(stringResource(R.string.payloads_view_on_phone))
                    }
                }
                OrbisButton(onClick = onCancel, modifier = firstOnce(2), compact = true) { Text(stringResource(R.string.payloads_cancel)) }
            }
        }
    }
}

/**
 * A payload's official page as a QR code to scan from the sofa, with its address under it, and Close, focused. The QR
 * is up to 8 dp a module (16 px on a 1080p TV), black on its own white quiet zone, so it reads the same in every theme.
 */
@Composable
private fun PayloadQrPanel(item: PayloadItem, @DrawableRes qr: Int, onClose: () -> Unit) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { closeFocus.requestFocus() }
    Row(
        Modifier.panel(colors, MaterialTheme.shapes.large, raised = true)
            .padding(Spacing.XLarge)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .testTag(PAYLOAD_QR_TAG),
        horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            val code = ImageBitmap.imageResource(qr)
            Image(
                code,
                stringResource(R.string.payloads_qr_description, item.name),
                Modifier.weight(1f, fill = false).qrSize(code, PayloadQrSize),
                filterQuality = FilterQuality.None,
            )
            Text(item.source.removePrefix("https://"), style = type.bodyMedium.mono(), color = colors.text)
        }
        Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Text(type.headlineSmall.asTitle().copying(heading(item), item.name), style = type.headlineSmall.asTitle(), color = colors.text)
            Text(stringResource(R.string.payloads_qr_hint), style = type.bodyMedium, color = colors.textMuted)
            OrbisButton(onClick = onClose, modifier = Modifier.padding(top = Spacing.Small).focusRequester(closeFocus), compact = true) {
                Text(stringResource(R.string.sheet_close))
            }
        }
    }
}

/**
 * The QR made at build time (scripts/make-payload-qrs.py) of a known payload's official page, or null: a payload named
 * only, such as a jailbreak, has no source and so no QR. PayloadQrTest decodes each one against its source.
 */
@DrawableRes
internal fun payloadPageQr(source: String): Int? = when (source) {
    "https://github.com/etaHEN/etaHEN" -> R.drawable.payload_qr_etahen_etahen
    "https://github.com/ps5-payload-dev/klogsrv" -> R.drawable.payload_qr_ps5_payload_dev_klogsrv
    "https://github.com/devchmod/TITAN-CORE" -> R.drawable.payload_qr_devchmod_titan_core
    "https://github.com/Pharaoh2k/ps5debug-NG" -> R.drawable.payload_qr_pharaoh2k_ps5debug_ng
    "https://github.com/aydencharles/onionHEN" -> R.drawable.payload_qr_aydencharles_onionhen
    else -> null
}

// 41 modules (version 4 and the quiet zone) at 8 dp each: 656 px on a 1080p TV, bigger than the PC tip's 164 dp.
private val PayloadQrSize = 328.dp

/** What an account activator changes on the console, known by its name alone; null for any other file. */
@StringRes
internal fun accountActivatorNote(fileName: String): Int? = when (PayloadLayout.payloadKey(fileName)) {
    "offact" -> R.string.payloads_note_offact
    "aio-activator", "ps5-account-activator" -> R.string.payloads_note_activator
    "np-fake-signin" -> R.string.payloads_note_fake_signin
    else -> null
}

/**
 * The confirmation for a pending Run or Boot change, with Cancel focused (the safe option). An account activator's also
 * says what it changes.
 */
@Composable
private fun ConfirmBlock(pending: PendingAction, knownPs4: Boolean, running: Activator?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(pending) { cancelFocus.requestFocus() }
    val bootOn = pending is PendingAction.Boot && pending.on
    val question = when (pending) {
        is PendingAction.Execute -> stringResource(R.string.payloads_confirm_run, pending.item.name)
        is PendingAction.Boot ->
            if (pending.on) stringResource(R.string.payloads_confirm_boot_on, pending.item.name)
            else stringResource(R.string.payloads_confirm_boot_off, pending.item.name)
    }
    val note = accountActivatorNote(pending.item.name)?.takeIf { !knownPs4 && (bootOn || pending is PendingAction.Execute) }
    val texts = listOfNotNull(question, note?.let { stringResource(it) }, if (note != null && bootOn) stringResource(R.string.payloads_note_boot) else null)
    TextOverButtons(
        // The focus is on Cancel: the pane's title is what TalkBack reads of the text.
        if (note != null) Modifier.semantics { paneTitle = texts.joinToString(" ") } else Modifier,
        Spacing.Small,
        text = {
            texts.forEach { Text(LocalTextStyle.current.copying(it, pending.item.name)) }
            if (pending.item.critical) ToneText(stringResource(R.string.payloads_critical), OrbisTheme.colors.error)
            if (bootOn) leftNote(pending.item, running)?.let { Text(it) }
            if (pending is PendingAction.Boot && pending.item.folderId == PayloadLayout.ONIONHEN_PLUGINS) Text(stringResource(R.string.payloads_boot_onionhen_plugins))
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) {
                Text(stringResource(R.string.payloads_cancel))
            }
            OrbisButton(onClick = onConfirm, main = true) {
                Text(stringResource(if (note == null) R.string.payloads_confirm else if (bootOn) R.string.payloads_boot_on_anyway else R.string.payloads_run_anyway))
            }
        }
    }
}

@Composable
private fun PayloadOutcome.text(isPs5: Boolean): String = when (this) {
    is PayloadOutcome.Executed -> stringResource(if (isPs5) R.string.payloads_sent_ps5 else R.string.payloads_sent, name)
    is PayloadOutcome.ExecuteNotSupported -> stringResource(R.string.payloads_no_loader)
    is PayloadOutcome.ExecutePortClosed -> stringResource(R.string.payloads_port_closed, name, port)
    is PayloadOutcome.ExecuteCut -> stringResource(R.string.payloads_cut, name, port)
    is PayloadOutcome.ExecuteFailed -> stringResource(R.string.payloads_run_failed, name)
    is PayloadOutcome.NoAnswer -> stringResource(R.string.session_error_unreachable)
    is PayloadOutcome.BootChanged -> when {
        on -> leftOf?.let { stringResource(R.string.payloads_boot_changed_on_left, name, it) } ?: stringResource(R.string.payloads_boot_changed_on, name)
        startsAnyway -> stringResource(R.string.payloads_boot_onionhen_plugins)
        else -> stringResource(R.string.payloads_boot_changed_off, name)
    }
    is PayloadOutcome.BootNotSupported -> stringResource(R.string.payloads_boot_not_supported)
    is PayloadOutcome.BootFailed -> stringResource(R.string.payloads_boot_failed, name)
}

@Composable
private fun PayloadOutcome.tone() = with(OrbisTheme.colors) { if (this@tone is PayloadOutcome.Executed || this@tone is PayloadOutcome.BootChanged) (if (own) text else ok) else error }

@Composable
internal fun FocusedButton(onClick: () -> Unit, label: String, key: Any, main: Boolean = false, takesFocus: Boolean = true) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(key, takesFocus) { if (takesFocus) focus.requestFocus() }
    OrbisButton(onClick = onClick, modifier = Modifier.focusRequester(focus), main = main) { Text(label) }
}

// The files some loader could run, so a missing Run button on one of them gets a reason.
private val LOADER_FILES = setOf(".elf", ".bin", ".self", ".lua", ".jar", ".js")

const val PAYLOAD_DIALOG_TAG = "payload_dialog"
const val PAYLOAD_QR_TAG = "payload_qr"
