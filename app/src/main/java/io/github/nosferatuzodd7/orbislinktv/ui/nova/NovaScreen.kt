package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ToneText
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asWritten
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asGroup
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.DiskSpace
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaFunction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaOffer
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaConfigChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopBar
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.DetailLine
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.NumericKeypad
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetButton
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetLook
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.fillWindow
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.keepFocusIn
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.kind
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.sheetConfirm
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DotShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageSign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.figures
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mark
import io.github.nosferatuzodd7.orbislinktv.ui.theme.naming
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.square
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.delay

/** What the page asks for; [NovaViewModel] does it. */
interface NovaEvents {
    fun start() {}
    fun connect(lanAccepted: Boolean = false) {}
    fun reconnect(lanAccepted: Boolean = false) {}
    fun agree() {}
    fun decline() {}

    /** Which of NOVA's settings stay ([NovaUiState.settingsDiffer]); Ask is neither, for now. */
    fun answer(choice: NovaConfigChoice) {}
    fun cancel() {}
    fun readDetails() {}
    fun pair() {}
    fun submitCode(code: String) {}
    fun cancelPairing() {}
    fun forget() {}
    fun setDiskSpace(on: Boolean) {}
    fun setNotices(on: Boolean) {}
    fun sendTestNotice(text: String) {}
}

@Composable
fun NovaRoute(viewModel: NovaViewModel, console: Console, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LifecycleStartEffect(viewModel) {
        viewModel.shown(true)
        onStopOrDispose { viewModel.shown(false) }
    }
    // The console is at the left and this TV at the right, in the picture and in the texts, whatever the language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { NovaScreen(console, state, viewModel, onDone) }
}

/** The questions and the details over the page; the version's question comes from the state ([NovaUiState.offer]). The network's is one for each button that asks it. */
private enum class NovaSheet { Offer, Settings, LanConnect, LanReconnect, Forget, Details, Update }

/** One of the buttons of the row. */
private class NovaButton(val label: String, val onClick: () -> Unit)

/**
 * A console's NOVA page: its state in one large word over a row of actions, the cable between the console and this TV as
 * a horizon of light under them, and below it the console's disks and this TV's choices. The code is typed on a page of
 * its own; questions and details are side sheets. The row's first button is always there, whatever its label, so the
 * focus has a place in every state; while the page asks the console something the row stays as it was.
 */
@Composable
fun NovaScreen(console: Console, state: NovaUiState, events: NovaEvents, onDone: () -> Unit) {
    val typing = state.step == NovaStep.EnterCode
    var opened by remember { mutableStateOf<NovaSheet?>(null) }
    val sheet = if (state.offer != null) NovaSheet.Offer else if (state.settingsDiffer) NovaSheet.Settings else opened
    val main = remember { FocusRequester() }
    val details = remember { FocusRequester() }
    // Where a closed sheet gives the focus back: to Details when that opened it, else to the first button.
    val back = remember { arrayOf(main) }
    val typed = remember { booleanArrayOf(false) }
    LaunchedEffect(sheet == null, typing) {
        if (typing) typed[0] = true
        if (sheet != null) return@LaunchedEffect // it takes the focus itself
        val to = if (typing) main else back[0] // the code's page has no Details
        if (!to.requestFocus()) {
            withFrameNanos {} // the row is composed only as the page is laid out
            to.requestFocus()
        }
        back[0] = main
    }
    BackHandler(enabled = typing, onBack = events::cancelPairing)
    // The page's own text is where the top bar would be: it is there only while it has the focus. The code's page keeps it.
    val bar = LocalTopBar.current
    DisposableEffect(bar, typing) {
        bar.steps = !typing
        onDispose { bar.steps = null }
    }
    var onBar by remember { mutableStateOf(false) }
    val hadFocus = remember { booleanArrayOf(false) }
    Box(Modifier.fillMaxSize().onFocusChanged { onBar = hadFocus[0] && !it.hasFocus; hadFocus[0] = it.hasFocus }) {
        val window = LocalWindowInfo.current.containerSize
        Spacer(Modifier.fillMaxSize().fillWindow(window).drawBehind { drawRect(Color.Black, alpha = VEIL); drawRect(TextShade) })
        Column(
            Modifier
                .fillMaxSize()
                .focusProperties { onEnter = { if (sheet != null) cancelFocusChange() } }
                .focusGroup()
                .then(if (typing) Modifier.padding(top = LocalTopInset.current) else Modifier.fillWindow(window)),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            if (typing) {
                PageTitle(console)
                CodeStep(state, main, events)
            } else {
                Page(console, state, events, window, main, details, typed[0], onBar && sheet == null, sheet != null, onDone) {
                    back[0] = if (it == NovaSheet.Details) details else main
                    if (it == NovaSheet.Details) events.readDetails()
                    opened = it
                }
            }
        }
        val leave = {
            when (sheet) {
                NovaSheet.Offer -> events.decline()
                NovaSheet.Settings -> events.answer(NovaConfigChoice.Ask)
                NovaSheet.Forget -> opened = NovaSheet.Details // which asked it
                else -> opened = null
            }
        }
        BackHandler(enabled = sheet != null, onBack = leave)
        if (sheet != null) NovaSheetPanel(sheet, state, events, leave, onForget = { if (!state.busy) opened = NovaSheet.Forget }) {
            back[0] = main
            opened = null
        }
    }
}

// Over the backdrop's own veil, the console page's: as much as the page's text needs over the brightest frame of its
// videos, at the strongest intensity and with the glow (ContrastTest).
internal const val VEIL = 0.52f

/** Under the text at the left, over the veil. */
internal val TextShadeStops = arrayOf(0.4f to Color.Black.copy(alpha = 0.5f), 0.95f to Color.Transparent)
private val TextShade = Brush.horizontalGradient(*TextShadeStops)

@Composable
private fun PageTitle(console: Console) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
        val address = " (${console.address})"
        val own = console.name.removeSuffix(address)
        val style = MaterialTheme.typography.headlineMedium
        PageSign(Sign.Nova)
        Row(Modifier.weight(1f, fill = false).semantics(mergeDescendants = true) { heading() }) {
            Text(style.naming(stringResource(R.string.nova_title, own), own), Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (own != console.name) Text(style.naming(address, address), style = style, maxLines = 1) // it tells two of one name apart: never shortened
        }
        ToneText(stringResource(R.string.nova_experimental), OrbisTheme.colors.warn, style = MaterialTheme.typography.labelMedium)
    }
}

/** The page's three parts: laid out from the bottom of the screen up, so that what is under the text stays where it is. */
private enum class Part { Foot, Horizon, Text }

@Composable
private fun Page(
    console: Console,
    live: NovaUiState,
    events: NovaEvents,
    window: IntSize,
    main: FocusRequester,
    details: FocusRequester,
    afterCode: Boolean,
    underBar: Boolean,
    underSheet: Boolean,
    onDone: () -> Unit,
    open: (NovaSheet) -> Unit,
) {
    // What it was before the page asked the console something: an answer is a moment away, and nothing jumps meanwhile.
    val before = remember { arrayOf(live) }
    if (!live.busy) before[0] = live
    val settled = before[0]
    // The newest version, of a NOVA that does not say which it is, is asked for: nobody has to be told to install it.
    var wantsNewest by remember(settled.panel.action) { mutableStateOf(false) }
    val steps = settled.panel.restartFirst && wantsNewest ||
        settled.choices.waiting.isNotEmpty() && settled.facts.session // with none running they go along with it
    val afterRestart = settled.afterRestart()
    val lacksSpace = settled.facts.session && settled.space == NovaFunction.Missing
    val lacksNotices = settled.facts.session && settled.notices == NovaFunction.Missing

    val held = remember { arrayOf<List<NovaButton>>(emptyList()) }
    val cancel = stringResource(R.string.consoles_add_cancel)
    val leave = stringResource(R.string.payloads_back)
    val action = settled.panel.action
    val label = action.label()
    val offered = action == NovaPanelAction.Update && settled.panel.restartFirst
    val update = NovaButton(stringResource(R.string.nova_update_how)) { open(NovaSheet.Update) }.takeIf { offered }
    val info = NovaButton(stringResource(R.string.nova_details)) { open(NovaSheet.Details) }
    val check = NovaButton(stringResource(R.string.nova_check_again), events::start)
    val connect = NovaButton(label) { if (settled.choices.lanAccepted) events.connect() else if (!live.busy) open(NovaSheet.LanConnect) }
    val reconnect = NovaButton(stringResource(R.string.nova_reconnect)) { if (settled.choices.lanAccepted) events.reconnect() else if (!live.busy) open(NovaSheet.LanReconnect) }
    val newest = NovaButton(label) { wantsNewest = true }.takeIf { action == NovaPanelAction.InstallNewest && !wantsNewest }
    val notice = stringResource(R.string.nova_notice_test)
    val test = NovaButton(stringResource(R.string.nova_send_test)) { events.sendTestNotice(notice) }
        .takeIf { settled.facts.session && settled.choices.notices && settled.notices == NovaFunction.Ready && Scope.NOTIFY_CONSOLE in settled.granted }
    val buttons = when {
        live.stage != null -> listOf(if (live.cancellable) NovaButton(cancel, events::cancel) else NovaButton(leave, onDone), info)
        live.busy -> held[0].ifEmpty { listOf(info) }
        settled.panel.state == NovaPanelState.Connected && action != NovaPanelAction.Pair ->
            if (steps) listOfNotNull(check, info, test) else listOfNotNull(update, info, newest, test, check)
        else -> listOfNotNull(
            when (action) {
                NovaPanelAction.Pair -> NovaButton(label, events::pair)
                NovaPanelAction.Reconnect -> reconnect
                NovaPanelAction.Connect -> connect
                NovaPanelAction.Update -> update ?: connect
                else -> check
            },
            reconnect.takeIf { settled.panel.orReconnect },
            newest,
            info,
        )
    }
    held[0] = buttons
    // OK pressed twice does not do what the second label says: the first button waits a moment after its label changed,
    // and when what was pressed was the keypad's.
    val first = buttons.first().label
    val labels = remember { intArrayOf(0) }
    var armed by remember(first) { mutableStateOf(labels[0]++ == 0 && !afterCode && first != cancel && first != leave) }
    LaunchedEffect(first) {
        delay(PressAgainMs)
        armed = true
    }

    val scroll = rememberScrollState()
    // With the focus on the row the page is at its top, or with more text than fits only as far down as shows it whole;
    // on the choices it is at its end.
    var rowEnd by remember { mutableIntStateOf(0) }
    var onChoices by remember { mutableStateOf(false) }
    val rest by remember { derivedStateOf { (rowEnd - scroll.viewportSize).coerceAtLeast(0) } }
    val goal by remember { derivedStateOf { if (onChoices) scroll.maxValue else rest } }
    LaunchedEffect(goal) { scroll.animateScrollTo(goal) }
    val row = remember { List(3) { FocusRequester() } }
    val left = remember { intArrayOf(0) } // the button that had the focus last

    val low = with(LocalDensity.current) { window.height.toDp() / fontScale } < 500.dp
    val overscan = overscanPadding()
    val side = overscan.calculateStartPadding(LocalLayoutDirection.current)
    val edge = overscan.calculateTopPadding()
    val wide = with(LocalDensity.current) { window.width.toDp() } - side * 2
    val shade by animateFloatAsState(if (underBar) 0f else 1f, tween(200), label = "text")
    SubcomposeLayout(Modifier.fillMaxSize().verticalScroll(scroll)) { constraints ->
        val fixed = Constraints.fixedWidth(constraints.maxWidth - 2 * side.roundToPx())
        val foot = subcompose(Part.Foot) {
            Column(
                // What goes with the focus on it (the second button, pressed; the test, its session lost) leaves it to the first.
                Modifier.keepFocusIn(listOf(buttons.map { it.label }, lacksSpace, lacksNotices), main),
            ) {
                Actions(
                    buttons, wide, armed,
                    { i -> (if (i == 0) Modifier.focusRequester(main) else Modifier.focusRequester(row[i - 1])).then(if (buttons[i].label == info.label) Modifier.focusRequester(details) else Modifier).onFocusChanged { if (it.isFocused) left[0] = i } },
                    Modifier.onFocusChanged { if (it.hasFocus) onChoices = false }.showsPageTop(scroll) { rest },
                )
                Spacer(Modifier.height(HorizonRoom))
                Row(Modifier.heightIn(min = 154.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge)) {
                    Box(Modifier.weight(1f)) {
                        Heading(R.string.nova_space)
                        Column { FreeSpace(console, live.copy(facts = settled.facts, space = settled.space), settled.step == NovaStep.Connecting && live.stage == null, lacksSpace, steps, low) }
                    }
                    Box(Modifier.weight(1.07f)) {
                        Heading(R.string.nova_choices)
                        Column(
                            Modifier
                                .focusProperties {
                                    onExit = {
                                        when (requestedFocusDirection) {
                                            FocusDirection.Up -> if (left[0] in 1..buttons.lastIndex) row[left[0] - 1].requestFocus() else main.requestFocus()
                                            FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                                        }
                                    }
                                }
                                .onFocusChanged { if (it.hasFocus) onChoices = true }
                                .showsPageTop(scroll) { scroll.maxValue }
                                .focusGroup(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (lacksSpace) Missing(R.string.nova_choice_space) else NovaSwitch(R.string.nova_choice_space, null, live.spaceOn, low, events::setDiskSpace)
                            if (lacksNotices) Missing(R.string.nova_choice_notices) else NovaSwitch(R.string.nova_choice_notices, R.string.nova_choice_notices_what, live.choices.notices, low, events::setNotices)
                        }
                    }
                }
            }
        }.single().measure(fixed)
        val gap = (if (low) 10.dp else 14.dp).roundToPx()
        val margin = edge.roundToPx()
        val room = window.height - 2 * margin - gap - foot.height
        // More to say than fits: first the word is smaller, then the line over it goes, then the page scrolls.
        val tight = (0..1).firstOrNull { subcompose(it) { Box(Modifier.clearAndSetSemantics {}) { Say(console, live, settled, steps, wantsNewest, afterRestart, low, it) } }.single().measure(fixed).height <= room } ?: 2
        val text = subcompose(Part.Text) { Box(Modifier.graphicsLayer { alpha = shade }) { Say(console, live, settled, steps, wantsNewest, afterRestart, low, tight) } }.single().measure(fixed)
        val top = maxOf(window.height - margin - foot.height - gap - text.height, margin)
        val rowTop = top + text.height + gap
        val rowBottom = rowTop + FocusTargetHeight.roundToPx()
        rowEnd = rowBottom + margin
        val height = rowTop + foot.height + margin
        val horizon = subcompose(Part.Horizon) { NovaHorizon(live.cable(steps && !wantsNewest, offered), live.readings, underSheet, console.name, console.address, console.kind, stringResource(R.string.nova_this_tv), side.roundToPx(), height - rowBottom) }.single().measure(Constraints.fixedWidth(constraints.maxWidth))
        layout(constraints.maxWidth, height) {
            horizon.place(0, rowBottom)
            text.place(side.roundToPx(), top)
            foot.place(side.roundToPx(), rowTop)
        }
    }
}

private const val PressAgainMs = 500L

/** What the first button says once the console has restarted, and so what the steps end with. */
@Composable
private fun NovaUiState.afterRestart() = copy(facts = facts.copy(answers = false, session = false, failed = false)).panel.action.label()

private fun NovaUiState.cable(waits: Boolean, offered: Boolean) = when (panel.state) {
    NovaPanelState.Connected -> if (waits) Cable.Waits else if (offered) Cable.Newer else Cable.On
    NovaPanelState.Working -> if (stage == null) Cable.Asks else Cable.Sends
    NovaPanelState.NotConnected -> Cable.Off
    NovaPanelState.NoAnswer -> Cable.Silent
    NovaPanelState.Failed -> Cable.Failed
}

@Composable
private fun NovaPanelAction.label() = stringResource(
    when (this) {
        NovaPanelAction.Connect -> R.string.nova_connect
        NovaPanelAction.Pair -> R.string.nova_pair
        NovaPanelAction.Reconnect -> R.string.nova_reconnect
        NovaPanelAction.Update -> R.string.nova_update
        NovaPanelAction.InstallNewest -> R.string.nova_install_newest
        NovaPanelAction.CheckAgain, NovaPanelAction.None -> R.string.nova_check_again
    },
)

/**
 * The row of actions, all as wide as the widest label asks; a fourth is its icon alone. With large text the labels
 * shrink together to the largest size at which the row fits [wide]. [each] is what a button's place adds to it.
 */
@Composable
private fun Actions(buttons: List<NovaButton>, wide: Dp, armed: Boolean, each: (Int) -> Modifier, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val named = buttons.take(3).map { it.label }
    val inside = if (buttons.size > 3) 14.dp else 20.dp
    val (size, width) = remember(named, buttons.size, wide, style, density) {
        val room = (wide - ActionGap * (buttons.size - 1) - (if (buttons.size > 3) FocusTargetHeight else 0.dp)) / named.size
        fun widest(sp: Int) = with(density) { named.maxOf { measurer.measure(it, style.copy(fontSize = sp.sp), softWrap = false).size.width }.toDp() } + inside * 2 + 1.dp
        // 14 on the screen at the least, whatever the system's own text size.
        val least = ceil(14 / density.fontScale).toInt()
        val sp = (18 downTo least).firstOrNull { widest(it) <= room } ?: least
        sp.sp to widest(sp).coerceIn(minOf(184.dp, room), room)
    }
    Row(
        modifier.focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(ActionGap),
    ) {
        buttons.forEachIndexed { i, button ->
            val icon = i == 3
            // The first is one place, whatever its label; the others are what they say, so one that goes takes the focus with it.
            key(if (i == 0) 0 else button.label) {
                OrbisButton(
                    onClick = { if (armed || i > 0) button.onClick() },
                    modifier = each(i).then(if (icon) Modifier.width(FocusTargetHeight).semantics { contentDescription = button.label } else Modifier.width(width)),
                    resting = OrbisTheme.colors.run { if (own) panel else glass },
                    main = i == 0,
                    grow = 1f, // it would eat the gap at one side only
                    side = inside,
                ) {
                    if (icon) Icon(OrbisIcons.Refresh, contentDescription = null, Modifier.size(20.dp))
                    else Text(button.label, Modifier.weight(1f), style = style.copy(fontSize = size), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val ActionGap = 16.dp

/** What a part of the page is, for TalkBack: on the screen its place says it. */
@Composable
private fun Heading(text: Int) = stringResource(text).let { Spacer(Modifier.fillMaxWidth().height(1.dp).semantics { heading(); contentDescription = it }) }

@Composable
private fun Panel(modifier: Modifier, above: Dp = Spacing.Large, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.panel(OrbisTheme.colors, MaterialTheme.shapes.medium).padding(Spacing.Large, above), verticalArrangement = Arrangement.spacedBy(Spacing.Small), content = content)

@Composable
private fun PanelTitle(text: Int) {
    val style = MaterialTheme.typography.titleSmall.asGroup()
    Text(style.naming(stringResource(text), stringResource(R.string.theme_own)), Modifier.semantics { heading() }, style = style)
}

@Composable
private fun Small(text: Int, modifier: Modifier = Modifier, low: Boolean = false) =
    Text(stringResource(text), modifier, style = MaterialTheme.typography.bodySmall.low(low), color = OrbisTheme.colors.textMuted)

/** The small text's lines, closer on a low page. */
private fun TextStyle.low(low: Boolean) = (if (low) copy(lineHeight = 20.sp) else this).open()

/** Its lines whole at both ends: what is said in several texts, one under the other, is as far apart as within one. */
private fun TextStyle.open() = copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

/** A plain truth about NOVA, in a list. */
@Composable
private fun Fact(text: Int, color: Color = OrbisTheme.colors.textMuted, low: Boolean = false) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val style = MaterialTheme.typography.bodySmall.low(low)
    Text("•", Modifier.clearAndSetSemantics {}, style = style, color = color)
    Text(stringResource(text), style = style, color = color)
}

// --- What it says ---

/** The state in a word, over it whose NOVA it is, and under it what it means; read out when they change. [tight]: 1 the word smaller, 2 no line over it. */
@Composable
private fun Say(console: Console, live: NovaUiState, settled: NovaUiState, steps: Boolean, wantsNewest: Boolean, afterRestart: String, low: Boolean, tight: Int) {
    val type = MaterialTheme.typography
    val word = when (live.panel.state) {
        NovaPanelState.Working -> when {
            live.cancelling -> R.string.nova_state_working
            live.stage == null -> R.string.nova_state_checking
            settled.facts.answers -> R.string.nova_state_working // on the settings of the NOVA that runs
            else -> R.string.nova_state_connecting
        }
        NovaPanelState.Failed -> R.string.nova_state_failed
        NovaPanelState.NoAnswer -> R.string.nova_state_silent
        NovaPanelState.NotConnected -> R.string.nova_state_off
        NovaPanelState.Connected -> if (steps && !wantsNewest) R.string.nova_state_waiting else R.string.nova_state_on
    }
    Column {
        Column(Modifier.semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Polite }) {
            if (tight < 2) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                val style = type.bodyLarge.copy(lineHeight = 24.sp)
                Text(stringResource(R.string.nova_title, console.name), Modifier.weight(1f, fill = false), style = style.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (settled.facts.answers) version(settled)?.let { Text(it, style = style.figures().copied(), color = OrbisTheme.colors.textMuted, maxLines = 1) }
                ToneText(stringResource(R.string.nova_experimental), OrbisTheme.colors.warn, style = style, maxLines = 1)
            }
            val size = if (tight > 0) 36 else if (low) 46 else 56
            Text(stringResource(word), Modifier.padding(top = if (low) 1.dp else 3.dp), style = type.displayLarge.copy(fontSize = size.sp, lineHeight = 1.08.em), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val style = (if (low) type.bodyLarge.copy(lineHeight = 1.35.em) else type.bodyLarge).open()
        val shown = steps && live.stage == null
        val offered = !steps && !live.busy && settled.panel.state == NovaPanelState.Connected && settled.panel.action == NovaPanelAction.Update
        // Two lines' room: with one or two, the word stays where it is.
        val two = with(LocalDensity.current) { (style.fontSize * style.lineHeight.let { if (it.isEm) it.value else it.value / style.fontSize.value } * 2).toDp() }
        ProvideTextStyle(style) {
            Column(Modifier.padding(top = if (low) 3.dp else 5.dp).widthIn(max = if (low) Dp.Unspecified else 690.dp).heightIn(min = if (shown) 0.dp else two).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                if (offered) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(OrbisIcons.themed(OrbisIcons.Newer), contentDescription = null, Modifier.size(20.dp))
                    Text(stringResource(R.string.nova_update_available, settled.newest.orEmpty().removePrefix("v")), fontWeight = FontWeight.SemiBold)
                }
                sentences(live, settled, steps, wantsNewest).forEach { (text, error) -> if (error) ErrorText(text) else Text(text) }
            }
        }
        if (shown) Steps(afterRestart, low)
    }
}

/** The NOVA that runs, as it says. */
@Composable
private fun version(state: NovaUiState) = state.running?.let { if (state.panel.upToDev2) stringResource(R.string.nova_version_up_to_dev2, it) else it }

/** What the page has to say, a line each, and whether it is an error. */
@Composable
private fun sentences(live: NovaUiState, settled: NovaUiState, steps: Boolean, wantsNewest: Boolean): List<Pair<String, Boolean>> {
    val stage = live.stage
    if (live.cancelling) return listOf(stringResource(R.string.nova_say_cancelling) to false)
    if (stage != null) return listOf(stringResource(stage.message) to false, stringResource(if (live.cancellable) R.string.nova_say_untouched else R.string.nova_say_goes_on) to false)
    if (live.busy) return listOf(stringResource(R.string.nova_say_talking) to false)
    val panel = settled.panel
    val action = panel.action
    val connected = panel.state == NovaPanelState.Connected
    val newest = settled.newest.orEmpty().removePrefix("v")
    // Silence is what that state says already.
    val note = live.note?.takeUnless { it.text == R.string.nova_error_unreachable && panel.state != NovaPanelState.Failed }
    // What went wrong says what to do: the state's sentence too would be too much to read, and to fit. Only what the steps are for stays.
    val saved = note?.text == R.string.nova_settings_saved
    val sentence = when {
        note?.error == true -> if (!steps) null else stringResource(if (wantsNewest) R.string.nova_say_to_update else R.string.nova_say_to_work)
        connected && wantsNewest && action == NovaPanelAction.InstallNewest -> stringResource(R.string.nova_say_install_newest, version(settled).orEmpty(), newest)
        connected && action == NovaPanelAction.Pair -> stringResource(if (steps) R.string.nova_say_permission_waiting else R.string.nova_say_permission)
        connected && steps -> stringResource(if (saved) R.string.nova_say_waiting else R.string.nova_say_to_work)
        connected -> stringResource(if (action == NovaPanelAction.InstallNewest) R.string.nova_say_inexact else if (action == NovaPanelAction.Update) R.string.nova_update_no_hurry else R.string.nova_connected)
        action == NovaPanelAction.Pair -> stringResource(R.string.nova_say_pair)
        action == NovaPanelAction.CheckAgain -> stringResource(R.string.nova_say_check)
        settled.facts.paired -> if (action == NovaPanelAction.Update) stringResource(R.string.nova_say_silent_newer, newest) else stringResource(R.string.nova_say_silent)
        else -> stringResource(R.string.nova_say_off)
    }
    // Generic, it gives its place to what turning on a choice asks for.
    val off = connected && !steps && note?.error != true && settled.facts.session && (settled.space == NovaFunction.Off || settled.notices == NovaFunction.Off)
    val lines = listOfNotNull(
        note?.takeUnless { steps && saved }?.let { stringResource(it.text, it.arg) to it.error },
        sentence?.let { it to false },
        live.noticeNote?.takeIf { connected }?.let { stringResource(it.text, it.arg) to it.error },
    ).distinct().let { if (steps || note?.error == true || note == null) it else it.sortedBy { line -> line.first != sentence } } // good news goes after the state, but the steps follow their own sentence
    val generic = stringResource(R.string.nova_connected)
    val asks = (stringResource(R.string.nova_choice_restart) to false).takeIf { off }
    // The newer version has a line of its own over these: that there is no hurry is said only when nothing else is.
    if (connected && !steps && action == NovaPanelAction.Update) return (lines.filter { it.first != generic && it.first != sentence } + listOfNotNull(asks)).ifEmpty { listOf(sentence.orEmpty() to false) }
    return if (asks != null) lines.filter { lines.size == 1 || it.first != generic } + asks else lines
}

/** What the person does so that NOVA starts again with what is new. */
@Composable
private fun Steps(action: String, low: Boolean) {
    val size = if (low) 15.sp else 17.sp
    FlowRow(Modifier.padding(top = if (low) 5.dp else 8.dp), horizontalArrangement = Arrangement.spacedBy(if (low) 14.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(stringResource(R.string.nova_step_restart), stringResource(R.string.nova_step_jailbreak), stringResource(R.string.nova_step_action, action)).forEachIndexed { i, step ->
            Step(i + 1, step, OrbisTheme.colors.run { if (own) warn else accent }, size, low)
        }
    }
}

@Composable
private fun Step(number: Int, text: String, ring: Color, size: TextUnit, low: Boolean = false) =
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(if (low) 8.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(if (low) 26.dp else 30.dp).border(2.dp, ring, DotShape), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelSmall.copy(fontSize = if (low) 14.sp else 15.sp, fontWeight = FontWeight.SemiBold))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = size, lineHeight = 1.3.em))
    }

// --- The free space ---

/** What is free on each disk that is there; what NOVA is before this TV is paired with it. [opening]: nothing is known yet. */
@Composable
private fun FreeSpace(console: Console, state: NovaUiState, opening: Boolean, lacks: Boolean, steps: Boolean, low: Boolean) {
    if (!opening && !state.facts.paired) return About(low)
    val internal = stringResource(R.string.nova_disk_internal)
    if (lacks) {
        BigDisk(internal, null, stringResource(R.string.nova_disk_absent))
        return Small(R.string.nova_function_missing, low = low)
    }
    if (!state.spaceOn && !(opening && state.choices.diskSpace == null)) {
        BigDisk(stringResource(R.string.nova_space_disks), null, stringResource(R.string.nova_disk_off), bar = false)
        return Small(R.string.nova_space_off, low = low)
    }
    val waiting = NovaSetting.DiskSpace in state.choices.waiting && !opening
    val live = state.disks.any { it.space != null }
    val reads = state.facts.session && state.space == NovaFunction.Ready
    // One that had a number keeps its place without it; one that is not there has none (Details says so).
    val there = state.disks.filter { it.space != null || !it.read }
    val none = stringResource(
        when {
            waiting -> R.string.nova_disk_waiting
            there.isEmpty() && (reads || opening) -> R.string.nova_disk_reading
            else -> R.string.nova_disk_unread
        },
    )
    val note = when {
        live && reads -> R.string.nova_space_live
        waiting && steps -> R.string.nova_space_waiting.takeIf { state.stage == null } // meanwhile there are no steps on the page
        state.facts.answers || opening -> null
        waiting -> R.string.nova_space_not_yet
        else -> R.string.nova_space_back
    }
    val usb = there.filter { "usb" in it.name }
    val rows = there.ifEmpty { listOf(NovaDisk("internal", null)) }.map { disk ->
        when (disk.name) {
            "internal" -> internal
            "external" -> stringResource(R.string.nova_disk_external)
            else -> if (usb.size == 1) stringResource(R.string.nova_disk_usb) else stringResource(R.string.nova_disk_usb_n, 1 + (disk.name.removePrefix("usb").toIntOrNull() ?: 0))
        } to disk.space
    }
    val ps4 = R.string.nova_disk_ps4.takeUnless { console.isPs5 || opening }
    when (rows.size) {
        1 -> BigDisk(rows[0].first, rows[0].second, none, note?.let { stringResource(it) })
        2 -> HalfDisks(rows, none)
        else -> DiskLines(rows, none, low)
    }
    val unavailable = R.string.nova_space_unavailable.takeIf { state.facts.session && !reads && !waiting && !live }
    (unavailable ?: if (rows.size == 1) ps4 else if (live) ps4 ?: note else note)?.let { Small(it, low = low) }
}

/** What NOVA is and what to know before it, while there is nothing to measure. */
@Composable
private fun About(low: Boolean) {
    Text(
        stringResource(R.string.nova_what),
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = if (low) 16.sp else 17.sp, lineHeight = if (low) 20.sp else 23.sp).open(),
    )
    for (fact in listOf(R.string.nova_cannot_files, R.string.nova_not_encrypted, R.string.nova_tried)) {
        Spacer(Modifier.height(if (low) 2.dp else 5.dp))
        Fact(fact, OrbisTheme.colors.text, low)
    }
}

/** The page's one disk: its number, large; [none] when there is none. [aside] is said at its right. */
@Composable
private fun BigDisk(name: String, space: DiskSpace?, none: String, aside: String? = null, bar: Boolean = true) = Column(Modifier.semantics(mergeDescendants = true) {}) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(name, Modifier.padding(end = Spacing.Medium).alignByBaseline(), style = MaterialTheme.typography.bodySmall.open())
        if (aside != null) Text(aside, Modifier.alignByBaseline(), style = MaterialTheme.typography.labelSmall.copy(lineHeight = 21.sp).open(), color = OrbisTheme.colors.textMuted)
    }
    if (space == null) Box(Modifier.heightIn(min = 42.dp), contentAlignment = Alignment.CenterStart) { NoNumber(none) }
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(gigabytes(space.freeBytes), Modifier.alignByBaseline(), style = numberStyle(36, 42), maxLines = 1)
        Text(stringResource(R.string.nova_disk_of, gigabytes(space.totalBytes)), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = OrbisTheme.colors.textMuted)
    }
    if (bar) UsedBar(space, 6.dp, Modifier.padding(top = 7.dp, bottom = 9.dp))
}

/** Two disks, side by side, both at the largest size at which neither's numbers break. */
@Composable
private fun HalfDisks(disks: List<Pair<String, DiskSpace?>>, none: String) = BoxWithConstraints {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall.open()
    val number = numberStyle(30, 36)
    val texts = disks.map { (_, space) -> space?.let { gigabytes(it.freeBytes) to stringResource(R.string.nova_disk_of, gigabytes(it.totalBytes)) } }
    val density = LocalDensity.current
    val (size, tall) = remember(texts, style, number, density, constraints.maxWidth) {
        val room = (constraints.maxWidth - with(density) { Spacing.XLarge.roundToPx() }) / 2
        fun fits(text: String, style: TextStyle, size: Int) = measurer.measure(text, style.copy(fontSize = size.sp), softWrap = false).size.width <= room
        val size = (15 downTo 8).firstOrNull { size -> texts.filterNotNull().all { (free, total) -> fits(free, number, size * 2) && fits(total, style, size) } } ?: 8
        // How tall a number and the line under it are: where there is none its place is kept, so both bars stay level at any text size.
        size to measurer.measure("0", number.copy(fontSize = (size * 2).sp)).size.height + measurer.measure("0", style.copy(fontSize = size.sp)).size.height
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge)) {
        disks.forEachIndexed { i, (name, space) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(name, style = style)
                texts[i]?.let { (free, total) ->
                    Text(free, style = number.copy(fontSize = (size * 2).sp), maxLines = 1)
                    Text(total, style = style.copy(fontSize = size.sp), color = OrbisTheme.colors.textMuted, maxLines = 1)
                } ?: Box(Modifier.height(with(density) { tall.toDp() }), contentAlignment = Alignment.CenterStart) { NoNumber(none) }
                UsedBar(space, 6.dp, Modifier.padding(top = 9.dp, bottom = 11.dp))
            }
        }
    }
}

/** Three disks or more, a line each, all at the largest size at which every one fits on its line. */
@Composable
private fun DiskLines(disks: List<Pair<String, DiskSpace?>>, none: String, low: Boolean) = BoxWithConstraints(Modifier.padding(bottom = 4.dp)) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall.copy(lineHeight = if (low) 21.sp else 23.sp).figures().open()
    val ink = OrbisTheme.colors.text
    val muted = OrbisTheme.colors.textMuted
    val texts = disks.map { (name, space) -> Triple(name, space?.let { gigabytes(it.freeBytes) }, space?.let { " " + stringResource(R.string.nova_disk_of, gigabytes(it.totalBytes)) }.orEmpty()) }
    // The word in a number's place is as large as one, or its line would be lower than the others.
    fun number(free: String?, total: String, size: Int) = buildAnnotatedString {
        withStyle(if (free == null) SpanStyle(muted, (size + 2).sp) else SpanStyle(ink, (size + 2).sp, FontWeight.SemiBold)) { append(free ?: none) }
        append(total)
    }
    val density = LocalDensity.current
    val size = remember(texts, none, style, density, constraints.maxWidth) {
        fun width(text: AnnotatedString, size: Int) = measurer.measure(text, style.copy(fontSize = size.sp), softWrap = false).size.width
        val gap = with(density) { Spacing.Medium.roundToPx() }
        (15 downTo 8).firstOrNull { size -> texts.all { (name, free, total) -> width(AnnotatedString(name), size) + gap + width(number(free, total, size), size) <= constraints.maxWidth } } ?: 8
    }
    Column {
        texts.forEachIndexed { i, (name, free, total) ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, Modifier.alignByBaseline(), style = style.copy(fontSize = size.sp, fontFamily = MaterialTheme.typography.bodySmall.fontFamily), maxLines = 1) // a label, not a figure
                    Text(number(free, total, size), Modifier.alignByBaseline(), style = style.copy(fontSize = size.sp), color = muted, maxLines = 1)
                }
                UsedBar(disks[i].second, 4.dp, Modifier.padding(bottom = if (low) 4.dp else 6.dp))
            }
        }
    }
}

@Composable
private fun NoNumber(word: String) = Text(word, style = MaterialTheme.typography.headlineSmall, color = OrbisTheme.colors.textMuted)

@Composable
private fun numberStyle(size: Int, line: Int) = MaterialTheme.typography.displayLarge.copy(fontSize = size.sp, lineHeight = line.sp).figures().open()

/** How full a disk is. */
@Composable
private fun UsedBar(space: DiskSpace?, height: Dp, modifier: Modifier) {
    val full = OrbisTheme.colors.run { if (own) text else accent }
    val track = OrbisTheme.colors.run { if (own) BarTone else divider }
    val square = square
    Spacer(
        modifier.fillMaxWidth().height(height).drawBehind {
            val corner = CornerRadius(if (square) 0f else size.height / 2)
            drawRoundRect(track, cornerRadius = corner)
            val used = space?.takeIf { it.totalBytes > 0 }?.let { 1f - it.freeBytes.toFloat() / it.totalBytes } ?: 0f
            if (used > 0f) drawRoundRect(full, size = Size(maxOf(size.width * used.coerceAtMost(1f), size.height), size.height), cornerRadius = corner)
        },
    )
}

private val BarTone = Color.White.copy(alpha = 0.2f)

/** In GB with one decimal, as the PC app: Android's own formatter drops it from 100 GB on. */
@Composable
private fun gigabytes(bytes: Long): String = stringResource(R.string.nova_disk_gb, String.format(LocalConfiguration.current.locales[0] ?: Locale.ROOT, "%.1f", bytes / 1e9)).replace(' ', '\u00A0')

// --- The choices ---

/** A choice this NOVA does not have: no switch that could do nothing. */
@Composable
private fun Missing(choice: Int) = Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) {}) {
    Text(stringResource(choice), style = MaterialTheme.typography.labelLarge.asWritten())
    Small(R.string.nova_choice_missing, Modifier.padding(top = 2.dp))
}

/** A line that turns something on or off, with [what] it does under its name: its knob's side says which, and TalkBack hears it as a switch. */
@Composable
private fun NovaSwitch(label: Int, what: Int?, on: Boolean, low: Boolean, onChange: (Boolean) -> Unit) {
    OrbisButton(
        onClick = { onChange(!on) },
        modifier = Modifier.fillMaxWidth().semantics {
            role = Role.Switch
            toggleableState = ToggleableState(on)
        },
        resting = OrbisTheme.colors.run { if (own) ChoiceFill else glass },
        row = true,
        side = 16.dp,
    ) {
        val ink = LocalContentColor.current
        Column(Modifier.weight(1f).padding(vertical = if (low) 9.dp else 10.dp)) {
            Text(stringResource(label))
            if (what != null) Text(stringResource(what), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall.low(low), color = ink.copy(alpha = OrbisTheme.colors.second))
        }
        val colors = OrbisTheme.colors
        val focused = ink == colors.onFocus
        val fill = if (focused) ink else colors.main.takeOrElse { colors.ok }
        val square = square
        val knob = if (focused) colors.focus else colors.onFocus.takeOrElse { colors.onMain }
        val off = if (colors.own) ink else colors.textMuted
        Spacer(
            Modifier.padding(start = Spacing.Large).size(44.dp, 26.dp).drawBehind {
                val line = 2.dp.toPx()
                val corner = CornerRadius(if (square) 0f else size.height / 2)
                if (on) drawRoundRect(fill, cornerRadius = corner)
                else drawRoundRect(off, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
                mark(square, if (on) knob else off, size.height / 2 - 6.dp.toPx(), Offset(if (on) size.width - size.height / 2 else size.height / 2, center.y))
            },
        )
    }
}

private val ChoiceFill = Color.White.copy(alpha = 0.08f)

// --- The code ---

@Composable
private fun CodeStep(state: NovaUiState, first: FocusRequester, events: NovaEvents) {
    val code = state.code
    var typed by remember { mutableStateOf("") }
    var short by remember { mutableStateOf(false) }
    // It fits, with less room around it on a low page; with both the interface and the system's text at their largest it scrolls.
    BoxWithConstraints { val around = if (maxHeight < 320.dp) Spacing.Small else Spacing.Large
    Row(Modifier.verticalScroll(rememberScrollState()).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Panel(Modifier.weight(1f).fillMaxHeight(), around) {
            Text(stringResource(if (code.onScreen) R.string.nova_code_on_screen else R.string.nova_code_help), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Column(Modifier.padding(vertical = Spacing.Small)) {
                code.endsAt?.let { end ->
                    val left by produceState(secondsTo(end), end) {
                        do {
                            value = secondsTo(end)
                            delay(500)
                        } while (value > 0)
                    }
                    DetailLine(R.string.nova_code_time, stringResource(R.string.nova_code_time_value, left / 60, left % 60))
                }
                DetailLine(R.string.nova_code_tries, code.triesLeft.toString())
            }
            val note = state.note
            Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                when {
                    state.acting -> Text(stringResource(R.string.nova_code_checking))
                    short -> ErrorText(stringResource(R.string.nova_code_short))
                    note?.error == true -> ErrorText(stringResource(note.text, note.arg))
                    note != null -> Text(stringResource(note.text, note.arg))
                    else -> Small(R.string.nova_code_leave)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomStart) { SheetButton(stringResource(R.string.consoles_add_cancel), events::cancelPairing, look = SheetLook.Plain) }
        }
        Panel(Modifier.fillMaxHeight(), around) {
            // The code is single-use: it does not stay on the keypad after the attempt.
            NumericKeypad(
                typed,
                { if (!state.acting) { typed = it; short = false } },
                {
                    if (state.acting) Unit
                    else if (typed.length < CodeLength) short = true
                    else { events.submitCode(typed); typed = "" }
                },
                maxLength = CodeLength, firstKeyFocus = first, slots = true, large = true,
            )
        }
    } }
}

private const val CodeLength = 6

private fun secondsTo(end: Long): Int = ((end - System.nanoTime() / 1_000_000 + 999) / 1_000).coerceAtLeast(0).toInt()

// --- The sheets ---

/** The questions, with the focus on the safe answer, and the details. [leave]: that answer, or Back; [agreed] closes one said yes to. */
@Composable
private fun NovaSheetPanel(sheet: NovaSheet, state: NovaUiState, events: NovaEvents, leave: () -> Unit, onForget: () -> Unit, agreed: () -> Unit) {
    val first = remember { FocusRequester() }
    val forget = remember { FocusRequester() }
    val last = remember { arrayOf(sheet) }
    LaunchedEffect(sheet) {
        (if (last[0] == NovaSheet.Forget && state.facts.paired) forget else first).requestFocus() // back from its question
        last[0] = sheet
    }
    SideSheet {
        when (sheet) {
            NovaSheet.Offer -> state.offer?.let { offerQuestion(it, first, leave, events::agree) }.orEmpty()
            NovaSheet.LanConnect, NovaSheet.LanReconnect -> sheetConfirm(
                stringResource(R.string.nova_lan_question),
                stringResource(R.string.nova_lan_explain),
                stringResource(R.string.nova_lan_accept),
                first,
                leave,
                { agreed(); if (sheet == NovaSheet.LanConnect) events.connect(lanAccepted = true) else events.reconnect(lanAccepted = true) },
                danger = false,
            )
            NovaSheet.Settings -> {
                SheetTitle(stringResource(R.string.nova_settings_question))
                Text(stringResource(R.string.nova_settings_explain), style = MaterialTheme.typography.bodyMedium, color = OrbisTheme.colors.textMuted)
                SheetButton(stringResource(R.string.nova_settings_not_now), leave)
                listOf(
                    SheetAction(stringResource(R.string.nova_settings_keep), first) { events.answer(NovaConfigChoice.KeepThere) },
                    SheetAction(stringResource(R.string.nova_settings_bring_back), changes = true) { events.answer(NovaConfigChoice.BringBack) },
                )
            }
            NovaSheet.Forget -> sheetConfirm(
                stringResource(R.string.nova_forget_question),
                stringResource(R.string.nova_forget_explain),
                stringResource(R.string.nova_forget),
                first,
                leave,
                { agreed(); events.forget() },
            )
            NovaSheet.Update -> {
                HowToUpdate(state)
                listOf(SheetAction(stringResource(R.string.sheet_close), first, onClick = leave))
            }
            NovaSheet.Details -> {
                Details(state, forget, onForget)
                listOf(SheetAction(stringResource(R.string.sheet_close), first, up = forget.takeIf { state.facts.paired }, onClick = leave))
            }
        }
    }
}

@Composable
private fun offerQuestion(offer: NovaOffer, first: FocusRequester, onNo: () -> Unit, onYes: () -> Unit): List<SheetAction> {
    val version = offer.tag.removePrefix("v")
    SheetTitle(stringResource(R.string.nova_offer_question, version))
    Column {
        DetailLine(R.string.nova_offer_version, version)
        DetailLine(R.string.nova_offer_size, Formatter.formatShortFileSize(LocalContext.current, offer.size.toLong()))
        DetailLine(R.string.nova_offer_from, NovaReleases.REPOSITORY.removePrefix("https://"), mono = !OrbisTheme.colors.own)
        DetailLine(R.string.nova_offer_licence, "GPL-3.0-or-later")
    }
    Text(stringResource(R.string.nova_offer_explain), style = MaterialTheme.typography.bodyMedium, color = OrbisTheme.colors.textMuted)
    return listOf(SheetAction(stringResource(R.string.consoles_add_cancel), first, onClick = onNo), SheetAction(stringResource(R.string.nova_download), changes = true, onClick = onYes))
}

@Composable
private fun SheetTitle(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)

/** Both versions, and what the person does: a NOVA that runs is never replaced by a second one. */
@Composable
private fun HowToUpdate(state: NovaUiState) {
    SheetTitle(stringResource(R.string.nova_update_title))
    Column {
        version(state)?.let { DetailLine(R.string.nova_update_here, it) }
        DetailLine(R.string.nova_update_newest, state.newest.orEmpty().removePrefix("v"))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(stringResource(R.string.nova_step_restart), stringResource(R.string.nova_step_jailbreak), stringResource(R.string.nova_update_step, state.afterRestart())).forEachIndexed { i, step ->
            Step(i + 1, step, LocalContentColor.current, 17.sp)
        }
    }
    Small(R.string.nova_update_why)
}

/** Whether this TV is paired, the permissions by their own names, what the Bridge reports and its latest events, what the app can do through NOVA, and Forget. */
@Composable
private fun ColumnScope.Details(state: NovaUiState, forget: FocusRequester, onForget: () -> Unit) {
    SheetTitle(stringResource(R.string.nova_details))
    // Not said before it is known: the page has just opened.
    if (state.facts.paired || state.step != NovaStep.Connecting) DetailLine(R.string.nova_this_tv, stringResource(if (state.facts.paired) R.string.nova_paired else R.string.nova_not_paired))
    PanelTitle(R.string.nova_details_permissions)
    val granted = if (state.facts.paired) state.granted else emptySet()
    if (granted.isEmpty()) Small(R.string.nova_details_none)
    Column { SCOPES.forEach { (scope, what) -> if (scope in granted) DetailLine(scope.name, stringResource(what), MaterialTheme.typography.bodySmall.copied()) } }
    (granted - SCOPES.keys).takeIf { it.isNotEmpty() }?.let { unused ->
        Text(stringResource(R.string.nova_details_unused, unused.joinToString { it.name }), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
    }
    if (state.facts.session) Report(state)
    PanelTitle(R.string.nova_can)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        listOf(R.string.nova_can_see, R.string.nova_can_notify, R.string.nova_cannot_files, R.string.nova_not_encrypted, R.string.nova_tried, R.string.nova_on_the_pc).forEach { Fact(it) }
    }
    if (state.facts.paired) SheetButton(stringResource(R.string.nova_forget), onForget, Modifier.focusRequester(forget), SheetLook.DangerLine)
}

@Composable
private fun ColumnScope.Report(state: NovaUiState) {
    val status = state.status
    PanelTitle(R.string.nova_status_title)
    Column {
        status.health?.let { DetailLine(R.string.nova_health, healthLabel(it)?.let { label -> stringResource(label) } ?: it) }
        status.firmware?.let { DetailLine(R.string.nova_firmware, it) }
        status.platform?.let { DetailLine(R.string.nova_platform, it) }
        status.bridgeVersion?.let { DetailLine(R.string.nova_bridge, it) }
        status.provider?.let { DetailLine(R.string.nova_provider, it) }
        status.uptimeMs?.let { DetailLine(R.string.nova_uptime, stringResource(R.string.nova_uptime_value, it / 3_600_000, it / 60_000 % 60)) }
        status.connections?.let { DetailLine(R.string.nova_connections, it.toString()) }
        if (state.disks.any { it.name == "external" && it.space == null && it.read }) DetailLine(R.string.nova_disk_external, stringResource(R.string.nova_disk_absent))
    }
    if (state.events.isEmpty()) return
    PanelTitle(R.string.nova_events_title)
    Column { state.events.forEach { DetailLine(it.time, listOf(it.name, it.detail).filter(String::isNotEmpty).joinToString(" · ")) } }
}

/** The permissions something on a console uses today, in plain words. */
private val SCOPES = mapOf(
    Scope.READ_SYSTEM to R.string.nova_scope_system,
    Scope.READ_TELEMETRY to R.string.nova_scope_telemetry,
    Scope.READ_DIAGNOSTICS to R.string.nova_scope_diagnostics,
    Scope.NOTIFY_CONSOLE to R.string.nova_scope_notify,
)

private fun healthLabel(health: String) = when (health) {
    "ok" -> R.string.nova_health_ok
    "degraded" -> R.string.nova_health_degraded
    "failing" -> R.string.nova_health_failing
    else -> null
}
