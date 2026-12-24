package io.github.nosferatuzodd7.orbislinktv.ui.nova

import android.animation.ValueAnimator
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.Scope
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaFunction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaOffer
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaReleases
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.NovaSetting
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.DetailLine
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.NumericKeypad
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetButton
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetLook
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.keepFocusIn
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.kind
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.sheetConfirm
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What the page asks for; [NovaViewModel] does it. */
interface NovaEvents {
    fun start() {}
    fun connect(lanAccepted: Boolean = false) {}
    fun reconnect() {}
    fun agree() {}
    fun decline() {}
    fun cancel() {}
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
    NovaScreen(console, state, viewModel, onDone)
}

/** The questions and the details over the page; the version's question comes from the state ([NovaUiState.offer]). */
private enum class NovaSheet { Offer, Lan, Forget, Details }

/** One of the two buttons under the cable. */
private class NovaButton(val label: String, val onClick: () -> Unit)

/**
 * A console's NOVA page: its state on a cable between the console and this TV, with the one thing to do next under it
 * (and at most one more beside it), then the free space, the choices and what this TV may do. The code is typed on a
 * page of its own; questions and details are side sheets. The first button is always there, whatever its label, so the
 * focus has a place in every state; while the page asks the console something it stays as it was and does nothing.
 */
@Composable
fun NovaScreen(console: Console, state: NovaUiState, events: NovaEvents, onDone: () -> Unit) {
    val typing = state.step == NovaStep.EnterCode
    var opened by remember { mutableStateOf<NovaSheet?>(null) }
    val sheet = if (state.offer != null) NovaSheet.Offer else opened
    val main = remember { FocusRequester() }
    val details = remember { FocusRequester() }
    val forget = remember { FocusRequester() }
    // Where a closed sheet gives the focus back: to the line that opened it, else to the main button.
    val back = remember { arrayOf(main) }
    LaunchedEffect(sheet == null, typing) {
        if (sheet != null) return@LaunchedEffect // it takes the focus itself
        back[0].requestFocus()
        back[0] = main
    }
    BackHandler(enabled = typing, onBack = events::cancelPairing)
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .focusProperties { onEnter = { if (sheet != null) cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
        ) {
            if (typing) {
                PageTitle(console)
                CodeStep(state, main, events)
            } else {
                Page(console, state, events, main, details, forget, onDone) {
                    back[0] = when (it) {
                        NovaSheet.Details -> details
                        NovaSheet.Forget -> forget
                        else -> main
                    }
                    opened = it
                }
            }
        }
        val leave = { if (sheet == NovaSheet.Offer) events.decline() else opened = null }
        BackHandler(enabled = sheet != null, onBack = leave)
        if (sheet != null) NovaSheetPanel(sheet, state, events, leave) {
            back[0] = main
            opened = null
        }
    }
}

@Composable
private fun PageTitle(console: Console) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.nova_title, console.name),
            Modifier.weight(1f, fill = false).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(stringResource(R.string.nova_experimental), style = MaterialTheme.typography.labelMedium, color = OrbisTheme.colors.warn)
    }
}

@Composable
private fun Page(
    console: Console,
    live: NovaUiState,
    events: NovaEvents,
    main: FocusRequester,
    details: FocusRequester,
    forget: FocusRequester,
    onDone: () -> Unit,
    open: (NovaSheet) -> Unit,
) {
    // What it was before the page asked the console something: an answer is a moment away, and nothing jumps meanwhile.
    val before = remember { arrayOf(NovaUiState()) }
    if (!live.busy) before[0] = live
    val settled = before[0]
    // The newest version, of a NOVA that does not say which it is, is asked for: nobody has to be told to install it.
    var wantsNewest by remember(settled.panel.action) { mutableStateOf(false) }
    val steps = settled.panel.restartFirst && (settled.panel.action == NovaPanelAction.Update || wantsNewest) ||
        settled.choices.waiting.isNotEmpty() && settled.facts.session // with none running they go along with it
    val afterRestart = settled.copy(facts = settled.facts.copy(answers = false, session = false, failed = false)).panel.action.label()

    val connect = { if (settled.choices.lanAccepted) events.connect() else if (!live.busy) open(NovaSheet.Lan) }
    val held = remember { arrayOf<List<NovaButton>>(emptyList()) }
    val label = settled.panel.action.label()
    val cancel = stringResource(R.string.consoles_add_cancel)
    val leave = stringResource(R.string.payloads_back)
    val again = stringResource(R.string.nova_check_again)
    val reconnect = stringResource(R.string.nova_reconnect)
    val buttons = when {
        live.stage != null -> listOf(if (live.cancellable) NovaButton(cancel, events::cancel) else NovaButton(leave, onDone))
        live.busy -> held[0].ifEmpty { listOf(NovaButton(leave, onDone)) }
        else -> listOfNotNull(
            when (settled.panel.action) {
                NovaPanelAction.Pair -> NovaButton(label, events::pair)
                NovaPanelAction.Reconnect -> NovaButton(label, events::reconnect)
                NovaPanelAction.Connect -> NovaButton(label, connect)
                // With one that runs it is for after the restart: the steps say so, and the button comes with it.
                NovaPanelAction.Update -> if (settled.panel.restartFirst) NovaButton(again, events::start) else NovaButton(label, connect)
                else -> NovaButton(again, events::start)
            },
            when {
                settled.panel.orReconnect -> NovaButton(reconnect, events::reconnect)
                settled.panel.action == NovaPanelAction.InstallNewest && !wantsNewest -> NovaButton(label) { wantsNewest = true }
                else -> null
            },
        )
    }
    held[0] = buttons
    // OK pressed twice does not undo what the first press asked for, nor leave: a button that became Cancel or Back waits a moment.
    val first = buttons.first().label
    var armed by remember(first) { mutableStateOf(first != cancel && first != leave) }
    LaunchedEffect(first) {
        delay(PressAgainMs)
        armed = true
    }
    val testable = settled.facts.session && settled.choices.notices && settled.notices == NovaFunction.Ready && Scope.NOTIFY_CONSOLE in settled.granted
    val lacksSpace = settled.facts.session && settled.space == NovaFunction.Missing
    val lacksNotices = settled.facts.session && settled.notices == NovaFunction.Missing

    val scroll = rememberScrollState()
    // With the focus on the buttons the page is at its top; with more text than fits, only as far down as shows them whole.
    val content = remember { arrayOf<LayoutCoordinates?>(null) }
    var buttonsEnd by remember { mutableIntStateOf(0) }
    var onButtons by remember { mutableStateOf(false) }
    val rest by remember { derivedStateOf { (buttonsEnd - scroll.viewportSize).coerceAtLeast(0) } }
    LaunchedEffect(rest) { if (onButtons) scroll.animateScrollTo(rest) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .onPlaced { content[0] = it }
            // What goes with the focus on it (the second button, pressed; the test, its session lost) leaves it to the main one.
            .keepFocusIn(listOf(buttons.size, testable, lacksSpace, lacksNotices, settled.facts.paired), main),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        PageTitle(console)
        Panel(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth()) {
                End(console.name, null) { Text(console.kind, style = MaterialTheme.typography.titleLarge) }
                StateLines(live, settled, steps, wantsNewest, Modifier.weight(1f))
                // Not said before it is known, with its line kept: the page has just opened.
                val pairing = if (live.facts.paired) R.string.nova_paired else if (live.acting) null else R.string.nova_not_paired
                End(stringResource(R.string.nova_this_tv), pairing?.let { stringResource(it) }.orEmpty()) {
                    Icon(OrbisIcons.Tv, contentDescription = null, Modifier.size(32.dp))
                }
            }
            if (steps && live.stage == null) Steps(afterRestart)
            Row(
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { row -> content[0]?.let { buttonsEnd = it.localPositionOf(row, Offset(0f, row.size.height.toFloat())).y.roundToInt() } }
                    .onFocusChanged { onButtons = it.hasFocus }
                    .padding(horizontal = EndWidth)
                    .showsPageTop(scroll) { rest },
                horizontalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                buttons.forEachIndexed { i, each ->
                    SheetButton(each.label, { if (armed) each.onClick() }, Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(main) else Modifier), SheetLook.Plain)
                }
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            Panel(Modifier.weight(1f).fillMaxHeight()) { FreeSpace(console, live, lacksSpace, steps) }
            Panel(Modifier.weight(1f).fillMaxHeight()) {
                PanelTitle(R.string.nova_choices)
                if (lacksSpace) Missing(R.string.nova_choice_space) else NovaSwitch(R.string.nova_choice_space, live.spaceOn, events::setDiskSpace)
                if (lacksNotices) Missing(R.string.nova_choice_notices) else NovaSwitch(R.string.nova_choice_notices, live.choices.notices, events::setNotices)
                Small(R.string.nova_choice_notices_what)
                if (testable) {
                    val test = stringResource(R.string.nova_notice_test)
                    SheetButton(stringResource(R.string.nova_send_test), { events.sendTestNotice(test) })
                }
                live.noticeNote?.let { NoteText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                when {
                    steps -> Unit // said there
                    !settled.facts.answers -> Small(R.string.nova_choice_goes_along)
                    settled.facts.session && !(lacksSpace && lacksNotices) -> Small(R.string.nova_choice_restart)
                }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            PanelTitle(R.string.nova_can)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    Fact(R.string.nova_can_see)
                    Fact(R.string.nova_can_notify)
                    Fact(R.string.nova_cannot_files)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                    Fact(R.string.nova_not_encrypted)
                    Fact(R.string.nova_tried)
                    Fact(R.string.nova_on_the_pc)
                }
            }
            Row(
                // Down from the choices, on the right, would land on Forget: it never gets the focus unasked.
                Modifier.focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Down) details.requestFocus() } }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge),
            ) {
                SheetButton(stringResource(R.string.nova_details), { open(NovaSheet.Details) }, Modifier.weight(1f).focusRequester(details))
                if (settled.facts.paired) SheetButton(stringResource(R.string.nova_forget), { if (!live.busy) open(NovaSheet.Forget) }, Modifier.weight(1f).focusRequester(forget), SheetLook.DangerLine)
            }
        }
    }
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

@Composable
private fun Panel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.panel(OrbisTheme.colors, MaterialTheme.shapes.medium).padding(Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.Small), content = content)

@Composable
private fun PanelTitle(text: Int) = Text(stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Small(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)

/** A plain truth about NOVA, in a list. */
@Composable
private fun Fact(text: Int) = Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
    Text("•", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodySmall)
    Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
}

/** A choice this NOVA does not have: no switch that could do nothing. */
@Composable
private fun Missing(choice: Int) = Column {
    Text(stringResource(choice), style = MaterialTheme.typography.labelMedium)
    Small(R.string.nova_function_missing)
}

@Composable
private fun NoteText(note: NovaNote, modifier: Modifier = Modifier, align: TextAlign? = null) {
    val text = stringResource(note.text, note.arg)
    if (note.error) ErrorText(text, modifier) else Text(text, modifier, textAlign = align)
}

/** The console or this TV, at its end of the cable. */
@Composable
private fun End(name: String, detail: String?, content: @Composable () -> Unit) = Column(Modifier.width(EndWidth).zIndex(1f), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(EndSize).background(OrbisTheme.colors.panelAlt, CircleShape).border(2.dp, OrbisTheme.colors.textMuted, CircleShape), contentAlignment = Alignment.Center) { content() }
    Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = OrbisTheme.colors.textMuted, textAlign = TextAlign.Center)
}

private val EndWidth = 128.dp
private val EndSize = 72.dp
private const val PressAgainMs = 500L

/** The state in a word over the cable, and under it what it means, in one or two sentences; read out when they change. */
@Composable
private fun StateLines(live: NovaUiState, settled: NovaUiState, steps: Boolean, wantsNewest: Boolean, modifier: Modifier) {
    val panel = settled.panel
    val state = live.panel.state
    val newer = panel.action == NovaPanelAction.Update
    val word = when (state) {
        NovaPanelState.Working -> R.string.nova_state_working
        NovaPanelState.Failed -> R.string.nova_state_failed
        NovaPanelState.NoAnswer -> R.string.nova_state_silent
        NovaPanelState.NotConnected -> R.string.nova_state_off
        NovaPanelState.Connected -> if (newer) R.string.nova_state_newer else if (steps && !wantsNewest) R.string.nova_state_waiting else R.string.nova_state_on
    }
    Column(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(EndSize / 2 - 4.dp), contentAlignment = Alignment.Center) { Text(stringResource(word), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Cable(state)
        // Two lines' room: with one or two, what is under them stays where it is.
        Column(Modifier.heightIn(min = 58.dp).padding(top = Spacing.Small), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val note = live.note
            // Silence is what this state says already.
            val said = note?.takeUnless { it.text == R.string.nova_error_unreachable && state != NovaPanelState.Failed }
            // What went wrong says what to do: the state's sentence too would be too much to read, and to fit. Only what the steps are for stays, level with it.
            if (said?.error == true) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NoteText(said)
                if (steps) Text(sentence(live, settled, steps, wantsNewest), Modifier.padding(start = 20.dp))
            } else {
                if (steps) said?.let { NoteText(it, align = TextAlign.Center) } // the sentence ends in the steps under it
                Text(sentence(live, settled, steps, wantsNewest), textAlign = TextAlign.Center)
                if (!steps) said?.let { NoteText(it, align = TextAlign.Center) }
            }
        }
    }
}

@Composable
private fun sentence(live: NovaUiState, settled: NovaUiState, steps: Boolean, wantsNewest: Boolean): String {
    val stage = live.stage
    if (live.cancelling) return stringResource(R.string.nova_say_cancelling)
    if (stage != null) return stringResource(stage.message) + " " + stringResource(if (live.cancellable) R.string.nova_say_untouched else R.string.nova_say_goes_on)
    if (live.busy) return stringResource(R.string.nova_say_talking)
    val panel = settled.panel
    val running = settled.running.orEmpty().let { if (panel.upToDev2) stringResource(R.string.nova_version_up_to_dev2, it) else it }
    val newest = settled.newest.orEmpty().removePrefix("v")
    val action = panel.action
    if (steps && live.note?.error == true) return stringResource(if (wantsNewest || action == NovaPanelAction.Update) R.string.nova_say_to_update else R.string.nova_say_to_work)
    return when {
        panel.state == NovaPanelState.Connected -> when {
            action == NovaPanelAction.Update -> stringResource(R.string.nova_say_newer, running, newest)
            wantsNewest && action == NovaPanelAction.InstallNewest -> stringResource(R.string.nova_say_install_newest, running, newest)
            else -> listOfNotNull(
                // With both things to do said, the version is left to the details.
                if (steps && action == NovaPanelAction.Pair) null
                else stringResource(if (action == NovaPanelAction.InstallNewest) R.string.nova_say_inexact else R.string.nova_say_on, running),
                if (action == NovaPanelAction.Pair) stringResource(R.string.nova_say_permission) else null,
                if (steps) stringResource(R.string.nova_say_waiting) else null,
            ).joinToString(" ")
        }
        action == NovaPanelAction.Pair -> stringResource(R.string.nova_say_pair)
        action == NovaPanelAction.CheckAgain -> stringResource(R.string.nova_say_check)
        settled.facts.paired -> listOfNotNull(
            stringResource(R.string.nova_say_silent),
            if (action == NovaPanelAction.Update) stringResource(R.string.nova_say_newer_there, newest) else null,
        ).joinToString(" ")
        else -> stringResource(R.string.nova_say_off)
    }
}

/** Whether the cable is moving, for tests. */
internal val CableMoves = SemanticsPropertyKey<Boolean>("CableMoves")

/**
 * The cable, by shape and not only by colour: whole when connected, broken on the console's side when NOVA is silent,
 * crossed out there after an error, dashed while there is none. Only while something is done does a light cross it, and
 * only on a page in front, with the system's animations and the app's motion on; it is drawn, never laid out again.
 */
@Composable
private fun Cable(state: NovaPanelState) {
    val c = OrbisTheme.colors
    val inFront = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val moves = state == NovaPanelState.Working && inFront && remember(inFront) { ValueAnimator.areAnimatorsEnabled() } && OrbisTheme.appearance.motion != Motion.Off
    val light = if (moves) rememberInfiniteTransition(label = "cable").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "light") else null
    Spacer(
        Modifier.fillMaxWidth().height(8.dp).semantics { this[CableMoves] = moves }.drawBehind {
            // On to the two circles, past this column's own edges.
            val out = ((EndWidth - EndSize) / 2).toPx() + 1.dp.toPx()
            val y = center.y
            val width = 4.dp.toPx()
            fun line(from: Float, to: Float, color: Color, dashed: Boolean = false) = drawLine(
                color, Offset(from, y), Offset(to, y), width, StrokeCap.Round,
                if (dashed) PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 9.dp.toPx())) else null,
            )
            fun slash(x: Float, lean: Float, color: Color) = drawLine(color, Offset(x - lean, y + 8.dp.toPx()), Offset(x + lean, y - 8.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
            val quiet = Color.White.copy(alpha = 0.4f)
            val gap = 10.dp.toPx()
            val left = -out
            val right = size.width + out
            val cut = size.width * 0.1f // clear of the word over the cable
            when (state) {
                NovaPanelState.Connected -> line(left, right, c.ok)
                NovaPanelState.NotConnected -> line(left + gap, right - gap, quiet, dashed = true)
                NovaPanelState.NoAnswer -> {
                    line(left + gap, cut - gap, quiet, dashed = true)
                    slash(cut, 3.dp.toPx(), c.warn)
                    slash(cut + 7.dp.toPx(), 3.dp.toPx(), c.warn)
                    line(cut + 7.dp.toPx() + gap, right, c.warn)
                }
                NovaPanelState.Failed -> {
                    line(left + gap, cut - 2 * gap, c.error, dashed = true)
                    slash(cut, 8.dp.toPx(), c.error)
                    slash(cut, -8.dp.toPx(), c.error)
                    line(cut + 2 * gap, right, c.error)
                }
                NovaPanelState.Working -> {
                    line(left, right, quiet)
                    if (light != null) {
                        val length = (right - left) * 0.2f
                        val at = left + (right - left - length) * light.value
                        line(at, at + length, c.text)
                    }
                }
            }
        },
    )
}

/** What the person does so that NOVA starts again with what is new. */
@Composable
private fun Steps(action: String) {
    Row(Modifier.fillMaxWidth().padding(top = Spacing.Small), horizontalArrangement = Arrangement.spacedBy(Spacing.Large), verticalAlignment = Alignment.CenterVertically) {
        listOf(stringResource(R.string.nova_step_restart), stringResource(R.string.nova_step_jailbreak), stringResource(R.string.nova_step_action, action)).forEachIndexed { i, step ->
            Row(Modifier.weight(if (i == 2) 1.6f else 1f).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).border(2.dp, OrbisTheme.colors.warn, CircleShape), contentAlignment = Alignment.Center) { Text("${i + 1}", style = MaterialTheme.typography.labelSmall) }
                Text(step, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// --- The free space ---

@Composable
private fun ColumnScope.FreeSpace(console: Console, state: NovaUiState, lacks: Boolean, steps: Boolean) {
    val waiting = NovaSetting.DiskSpace in state.choices.waiting && state.facts.paired
    val live = state.disks.any { it.space != null }
    val reads = state.facts.session && state.space == NovaFunction.Ready
    // Only before the first answer: once there are rows they stay, with what is known of each.
    val first = state.spaceOn && state.disks.isEmpty() && !waiting && (reads || state.busy && state.facts.paired && state.stage == null)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        PanelTitle(R.string.nova_space)
        if (live) Text(stringResource(R.string.nova_space_live), style = MaterialTheme.typography.labelSmall, color = OrbisTheme.colors.textMuted)
    }
    if (lacks) return Small(R.string.nova_function_missing)
    if (!state.spaceOn) return Small(R.string.nova_space_off)
    val none = stringResource(if (waiting) R.string.nova_disk_waiting else R.string.nova_disk_unread)
    val reading = stringResource(R.string.nova_space_reading)
    Column(if (first) Modifier.clearAndSetSemantics { contentDescription = reading } else Modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val usb = state.disks.filter { "usb" in it.name }
        state.disks.ifEmpty { listOf(NovaDisk("internal", null, read = false), NovaDisk("external", null, read = false)) }.forEach { disk ->
            val name = when (disk.name) {
                "internal" -> stringResource(R.string.nova_disk_internal)
                "external" -> stringResource(R.string.nova_disk_external)
                else -> if (usb.size == 1) stringResource(R.string.nova_disk_usb) else stringResource(R.string.nova_disk_usb_n, 1 + (disk.name.removePrefix("usb").toIntOrNull() ?: 0))
            }
            DiskRow(name, disk, if (disk.read) stringResource(R.string.nova_disk_absent) else none, skeleton = first)
            if (disk.name == "internal" && !console.isPs5) Small(R.string.nova_disk_ps4)
        }
    }
    when {
        live || first -> null
        waiting -> if (steps) R.string.nova_space_waiting else R.string.nova_space_not_yet
        reads -> null // read, and nothing there: each row says so
        state.facts.session -> R.string.nova_space_unavailable
        state.facts.paired -> R.string.nova_space_back
        else -> R.string.nova_space_not_yet
    }?.let { Small(it) }
}

/** A disk: what is free of what, and how full it is as a bar; [none] when there is no number. One height in every case. */
@Composable
private fun DiskRow(name: String, disk: NovaDisk, none: String, skeleton: Boolean) {
    val c = OrbisTheme.colors
    val type = MaterialTheme.typography
    val space = disk.space
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = type.bodySmall)
            val value = if (space != null || skeleton) stringResource(R.string.nova_disk_free, gigabytes(space?.freeBytes ?: 0), gigabytes(space?.totalBytes ?: 0)) else none
            Text(
                value,
                if (skeleton) Modifier.background(SkeletonTone, MaterialTheme.shapes.extraSmall) else Modifier,
                style = type.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = if (skeleton) Color.Transparent else if (space == null) c.textMuted else c.text,
            )
        }
        Spacer(
            Modifier.fillMaxWidth().height(6.dp).drawBehind {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(SkeletonTone, cornerRadius = corner)
                val used = space?.takeIf { it.totalBytes > 0 }?.let { 1f - it.freeBytes.toFloat() / it.totalBytes } ?: 0f
                if (used > 0f) drawRoundRect(c.text, size = Size(maxOf(size.width * used.coerceAtMost(1f), size.height), size.height), cornerRadius = corner)
            },
        )
    }
}

private val SkeletonTone = Color.White.copy(alpha = 0.18f)

/** In GB with one decimal, as the PC app: Android's own formatter drops it from 100 GB on. */
@Composable
private fun gigabytes(bytes: Long): String = stringResource(R.string.nova_disk_gb, String.format(LocalConfiguration.current.locales[0] ?: Locale.ROOT, "%.1f", bytes / 1e9)).replace(' ', '\u00A0')

// --- The choices ---

/** A line that turns something on or off: its knob's side says which, and TalkBack hears it as a switch. */
@Composable
private fun NovaSwitch(label: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    OrbisButton(
        onClick = { onChange(!on) },
        modifier = Modifier.fillMaxWidth().semantics {
            role = Role.Switch
            toggleableState = ToggleableState(on)
        },
        grow = 1f,
    ) {
        Text(stringResource(label), Modifier.weight(1f).padding(vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
        val ink = LocalContentColor.current
        val focused = ink == OrbisTheme.colors.onFocus
        val fill = if (focused) ink else OrbisTheme.colors.ok
        val knob = if (focused) OrbisTheme.colors.focus else OrbisTheme.colors.onFocus
        Spacer(
            Modifier.padding(start = Spacing.Medium).size(44.dp, 26.dp).drawBehind {
                val line = 2.dp.toPx()
                val corner = CornerRadius(size.height / 2)
                if (on) drawRoundRect(fill, cornerRadius = corner)
                else drawRoundRect(ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
                drawCircle(if (on) knob else ink, size.height / 2 - 6.dp.toPx(), Offset(if (on) size.width - size.height / 2 else size.height / 2, center.y))
            },
        )
    }
}

// --- The code ---

@Composable
private fun CodeStep(state: NovaUiState, first: FocusRequester, events: NovaEvents) {
    val code = state.code
    var typed by remember { mutableStateOf("") }
    var short by remember { mutableStateOf(false) }
    // It fits; with both the interface and the system's text at their largest it scrolls, and no key is squeezed.
    Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Panel(Modifier.weight(1f)) {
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
                    note != null -> NoteText(note)
                    else -> Small(R.string.nova_code_leave)
                }
            }
            SheetButton(stringResource(R.string.consoles_add_cancel), events::cancelPairing, look = SheetLook.Plain)
        }
        Panel(Modifier) {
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
    }
}

private const val CodeLength = 6

private fun secondsTo(end: Long): Int = ((end - System.nanoTime() / 1_000_000 + 999) / 1_000).coerceAtLeast(0).toInt()

// --- The sheets ---

/** The questions, with the focus on the safe answer, and the details. [leave]: that answer, or Back; [agreed] closes one said yes to. */
@Composable
private fun NovaSheetPanel(sheet: NovaSheet, state: NovaUiState, events: NovaEvents, leave: () -> Unit, agreed: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(sheet) { first.requestFocus() }
    SideSheet {
        when (sheet) {
            NovaSheet.Offer -> state.offer?.let { offerQuestion(it, first, leave, events::agree) }.orEmpty()
            NovaSheet.Lan -> sheetConfirm(
                stringResource(R.string.nova_lan_question),
                stringResource(R.string.nova_lan_explain),
                stringResource(R.string.nova_lan_accept),
                first,
                leave,
                { agreed(); events.connect(lanAccepted = true) },
                danger = false,
            )
            NovaSheet.Forget -> sheetConfirm(
                stringResource(R.string.nova_forget_question),
                stringResource(R.string.nova_forget_explain),
                stringResource(R.string.nova_forget),
                first,
                leave,
                { agreed(); events.forget() },
            )
            NovaSheet.Details -> {
                Details(state)
                listOf(SheetAction(stringResource(R.string.sheet_close), first, onClick = leave))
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
        DetailLine(R.string.nova_offer_from, NovaReleases.REPOSITORY.removePrefix("https://"))
        DetailLine(R.string.nova_offer_licence, "GPL-3.0-or-later")
    }
    Text(stringResource(R.string.nova_offer_explain), style = MaterialTheme.typography.bodyMedium, color = OrbisTheme.colors.textMuted)
    return listOf(SheetAction(stringResource(R.string.consoles_add_cancel), first, onClick = onNo), SheetAction(stringResource(R.string.nova_download), onClick = onYes))
}

@Composable
private fun SheetTitle(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)

/** The technical side: the permissions by their own names, what the Bridge reports and its latest events. */
@Composable
private fun ColumnScope.Details(state: NovaUiState) {
    SheetTitle(stringResource(R.string.nova_details))
    PanelTitle(R.string.nova_details_permissions)
    val granted = if (state.facts.paired) state.granted else emptySet()
    if (granted.isEmpty()) Small(R.string.nova_details_none)
    Column { SCOPES.forEach { (scope, what) -> if (scope in granted) DetailLine(scope.name, stringResource(what)) } }
    (granted - SCOPES.keys).takeIf { it.isNotEmpty() }?.let { unused ->
        Text(stringResource(R.string.nova_details_unused, unused.joinToString { it.name }), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
    }
    if (!state.facts.session) return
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
