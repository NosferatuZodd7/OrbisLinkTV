// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopBar
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.Openers
import io.github.nosferatuzodd7.orbislinktv.ui.ReportScroll
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.ui.settings.accountLabel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DisplayFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.MonoFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PremiereColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeBottomEdge
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** How long a tile keeps the focus before the hero follows it: passing over tiles swaps nothing. */
internal const val HERO_DEBOUNCE_MS = 250L

/** The billboard's focus targets that other parts of the screen send the focus back to. */
@Stable
internal class BillboardFocus {
    /** The hero's first action: Play, Wake, Register this TV or Add by address. Never moves, never changes size. */
    val primary = FocusRequester()
    val more = FocusRequester()
    /** The sheet's first control, and the forget confirmation's Cancel. */
    val sheet = FocusRequester()
    val sheetCancel = FocusRequester()
    /** The row's Add by address tile, which opens a page that replaces the billboard. */
    val addTile = FocusRequester()
    /** The tile focused last: where the row sends the focus back when it is composed anew under a closing page. */
    var lastTile: FocusRequester? = null
    /** Outlives the billboard while a page covers it, so the tile that opened the page is still there to return to. */
    val row = LazyListState()
    private val tiles = mutableMapOf<String, FocusRequester>()
    fun tile(id: String): FocusRequester = tiles.getOrPut(id) { FocusRequester() }
}

/** What the primary slot does now; every label is laid out at once so the slot keeps one width. */
private enum class Slot(val label: Int, val icon: ImageVector) {
    Play(R.string.hero_play, OrbisIcons.Play),
    Wake(R.string.console_wake, OrbisIcons.Power),
    Register(R.string.hero_register, OrbisIcons.Link),
    Add(R.string.consoles_add_by_address, OrbisIcons.Plus),
}

private val ConsoleSlots = listOf(Slot.Play, Slot.Wake, Slot.Register)

/** A secondary action of the hero; drawn by position, so a hero swap reuses the button (and keeps its focus). */
private class Action(
    val label: String,
    val icon: ImageVector?,
    val requester: FocusRequester?,
    val onClick: () -> Unit,
    /** Folded to its icon until focused; read out as this. */
    val description: String? = null,
)

/**
 * The home screen's billboard: the hero console (state, name, last session) bottom-weighted over the backdrop, its
 * actions in a fixed row, and "Your consoles" peeking at the bottom edge. The hero follows the focused tile after
 * [HERO_DEBOUNCE_MS]. The page runs the screen's full height and width (past the overscan margins, which its content
 * keeps as padding), so nothing is cut short by a margin, and the top bar steps aside once the focus is below the
 * hero's actions.
 */
@Composable
internal fun Billboard(
    state: ConsolesUiState,
    hero: Console?,
    focus: BillboardFocus,
    events: ConsolesEvents,
    lastSession: (String) -> LastSession?,
    storeBanner: (@Composable () -> Unit)?,
    onRegister: () -> Unit,
    onOpenForm: (FocusRequester) -> Unit,
    onOpenSheet: (String, FocusRequester) -> Unit,
    onReceiveFromPc: (() -> Unit)?,
    onOpenPayloads: (Console) -> Unit,
    onOpenNova: ((Console) -> Unit)?,
) {
    val scroll = rememberScrollState()
    ReportScroll(scroll)
    val bar = LocalTopBar.current
    DisposableEffect(bar) { onDispose { bar.hideBelow = null } }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val overscan = overscanPadding()
    val edge = overscan.calculateLeftPadding(LayoutDirection.Ltr)
    val bottomEdge = overscan.calculateBottomPadding()
    val openers = rememberOpeners(3)

    var pendingHero by remember { mutableStateOf<String?>(null) }
    var focusedTile by remember { mutableStateOf<String?>(null) }
    val currentHero by rememberUpdatedState(hero?.id)
    LaunchedEffect(pendingHero) {
        val id = pendingHero ?: return@LaunchedEffect
        delay(HERO_DEBOUNCE_MS)
        if (id != currentHero) events.openConsole(id)
    }
    // A focused control comes no closer than this to the top and the bottom edges (the bottom overscan, and room for a
    // tile's ring): the page moves only as far as it must, so the hero stays in view over the row.
    val vertical = remember(density, bottomEdge) {
        with(density) { MarginBringIntoView(top = 96.dp.toPx(), bottom = (bottomEdge + 20.dp).toPx()) }
    }
    val startOrMenu = Modifier.onPreviewKeyEvent { event ->
        if (event.key != Key.ButtonStart && event.key != Key.Menu) return@onPreviewKeyEvent false
        val id = focusedTile ?: hero?.id ?: return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyDown) onOpenSheet(id, focusedTile?.let(focus::tile) ?: focus.more)
        true
    }

    // From the window, not BoxWithConstraints: its dp lag behind an interface size change by a frame. The billboard runs
    // the window's width and its height below the top margin.
    val window = LocalWindowInfo.current.containerSize
    val (screenWidth, pageHeight) = with(density) { window.width.toDp() to window.height.toDp() - overscan.calculateTopPadding() }
    // The backdrop graded by the hero's state, as its tile is: standby darker and a little amber, unknown mostly black.
    val dim by animateFloatAsState(grade(hero?.state).first, tween(200), label = "hero grade")
    val warm by animateFloatAsState(grade(hero?.state).second, tween(200), label = "hero warmth")
    val amber = OrbisTheme.colors.warn
    val overscanTop = with(density) { overscan.calculateTopPadding().toPx() }
    // The bottom edge fades to black: the peeking row is never cut mid-glyph by the screen's edge.
    Box(
        Modifier
            .fillMaxSize()
            .bleed(edge, bottomEdge)
            .drawBehind {
                // Up past the top overscan margin too, under the top bar.
                val whole = Size(size.width, size.height + overscanTop)
                drawRect(Color.Black, Offset(0f, -overscanTop), whole, alpha = dim)
                drawRect(amber, Offset(0f, -overscanTop), whole, alpha = warm)
            }
            .fadeBottomEdge()
            .then(startOrMenu),
    ) {
        val contentWidth = screenWidth - edge * 2
        // The actions sit at the same share of the height at every interface size; the hero's text grows upwards.
        val actionsTop = pageHeight * 0.583f
        val tileWidth = (contentWidth - TileGap * 3) / 4
        CompositionLocalProvider(LocalBringIntoViewSpec provides vertical) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(Modifier.padding(horizontal = edge).fillMaxWidth().heightIn(min = actionsTop - 24.dp)) {
                    Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        storeBanner?.let { Box(Modifier.padding(top = LocalTopInset.current)) { it() } }
                        HeroText(state, hero, lastSession)
                    }
                }
                Spacer(Modifier.height(24.dp))
                HeroActions(
                    state = state,
                    hero = hero,
                    focus = focus,
                    openers = openers,
                    events = events,
                    onRegister = onRegister,
                    onOpenForm = onOpenForm,
                    onOpenSheet = onOpenSheet,
                    onReceiveFromPc = onReceiveFromPc,
                    onOpenPayloads = onOpenPayloads,
                    onOpenNova = onOpenNova,
                    modifier = Modifier
                        .padding(horizontal = edge)
                        // The bar steps aside below the actions: from where the focus is, never from where it has been.
                        .onGloballyPositioned { bar.hideBelow = it.boundsInRoot().bottom }
                        // Back in the hero, the page is at its top again, so the bar's state depends on the focus alone.
                        .onFocusChanged { if (it.hasFocus) scope.launch { scroll.animateScrollTo(0) } },
                )
                if (state.consoles.isNotEmpty()) {
                    Spacer(Modifier.height(32.dp))
                    Text(
                        stringResource(R.string.consoles_title),
                        Modifier.padding(horizontal = edge),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    TileRow(
                        state = state,
                        hero = hero,
                        focus = focus,
                        edge = edge,
                        tileWidth = tileWidth,
                        onTileFocus = { id, focused ->
                            if (focused) {
                                focusedTile = id
                                if (id != null) pendingHero = id
                            } else if (focusedTile == id) {
                                focusedTile = null
                            }
                        },
                        onRowLeft = { pendingHero = null },
                        onOpen = { console ->
                            if (console.id != hero?.id) events.openConsole(console.id)
                            focus.primary.requestFocus()
                        },
                        onLongPress = { console -> onOpenSheet(console.id, focus.tile(console.id)) },
                        onOpenForm = onOpenForm,
                        onSearch = events::searchAgain,
                        onReceiveFromPc = onReceiveFromPc,
                    )
                }
                Spacer(Modifier.height(bottomEdge + 24.dp))
            }
        }
    }
}

/** The hero's text: a cross-fade between consoles (or the searching, empty and error states), bottom-aligned. */
@Composable
private fun HeroText(state: ConsolesUiState, hero: Console?, lastSession: (String) -> LastSession?) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    AnimatedContent(
        targetState = hero?.id,
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) using null },
        contentAlignment = Alignment.BottomStart,
        label = "hero",
    ) { id ->
        val console = state.consoles.firstOrNull { it.id == id }
        Column(Modifier.widthIn(max = HeroWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (console == null) {
                val (title, hint) = when {
                    state.isSearching -> R.string.hero_searching to null
                    state.searchError != null -> state.searchError.messageRes() to R.string.hero_error_hint
                    else -> R.string.consoles_empty to R.string.hero_empty_hint
                }
                HeroName(stringResource(title))
                hint?.let { Text(stringResource(it), Modifier.widthIn(max = 560.dp), style = type.bodyLarge, color = colors.textMuted) }
            } else {
                StateChip(console, state.isRegistered(console.id))
                HeroName(console.name)
                lastSession(console.id)?.let {
                    Text(lastPlayed(it, System.currentTimeMillis()), style = type.bodyLarge, color = colors.textMuted)
                }
                val selected = state.selected?.takeIf { it.consoleId == console.id }
                when {
                    selected?.error != null -> ErrorText(selected.error.message(address = console.name))
                    selected?.wakeSent == true -> Text(stringResource(R.string.console_wake_sent), Modifier.widthIn(max = 560.dp), style = type.bodyLarge)
                    selected?.isBusy == true && !state.isRegistered(console.id) -> Text(stringResource(R.string.register_in_progress))
                }
            }
        }
    }
}

/**
 * The hero's name in the display face: 56 sp, stepping down to 44 and 36 to fit in two lines, then cut with an
 * ellipsis (the full name is in the sheet and read out). It ignores the system's larger font: it is big already, and
 * stepping down keeps it to two lines.
 */
@Composable
private fun HeroName(name: String, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1f))) {
        val measurer = rememberTextMeasurer()
        val base = MaterialTheme.typography.displayLarge
        BoxWithConstraints(modifier) {
            val width = constraints.maxWidth
            val style = remember(name, width, base) {
                val styles = HeroSteps.map { base.copy(fontSize = base.fontSize * it, lineHeight = base.lineHeight * it) }
                styles.firstOrNull { measurer.measure(name, it, maxLines = 2, constraints = Constraints(maxWidth = width)).let { r -> !r.hasVisualOverflow } }
                    ?: styles.last()
            }
            Text(name, Modifier.semantics { heading() }, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val HeroSteps = listOf(1f, 44f / 56f, 36f / 56f)
private val HeroWidth = 640.dp

/** State dot and word, the console's kind and, when this TV is not registered on it, that. Not focusable; announced politely. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StateChip(console: Console, isRegistered: Boolean) {
    val colors = OrbisTheme.colors
    val style = MaterialTheme.typography.bodySmall
    // Each part on its own: a narrow width (a larger interface, a long translation) wraps them instead of overlapping.
    FlowRow(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(console.state.dotColor(colors), CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(console.state.labelRes()), style = style.copy(fontWeight = FontWeight.SemiBold))
        }
        Text(console.kind, style = style, color = colors.textMuted)
        if (!isRegistered) Text(stringResource(R.string.console_unregistered), style = style, color = colors.textMuted)
    }
}

/** "Last played yesterday, 1 h 12 min, 1080p 60 fps": when (in days), how long, and the picture. */
@Composable
private fun lastPlayed(session: LastSession, now: Long): String {
    val zone = ZoneId.systemDefault()
    val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(session.endedAt).atZone(zone).toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate()).toInt()
    val whenText = when {
        days <= 0 -> stringResource(R.string.when_today)
        days == 1 -> stringResource(R.string.when_yesterday)
        else -> pluralStringResource(R.plurals.when_days_ago, days, days)
    }
    val minutes = (session.durationMs / 60_000).toInt().coerceAtLeast(1)
    val duration = if (minutes >= 60) stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60) else stringResource(R.string.duration_minutes, minutes)
    val picture = when {
        session.height <= 0 -> null
        session.fps > 0 -> stringResource(R.string.picture_lines_fps, session.height, session.fps)
        else -> stringResource(R.string.picture_lines, session.height)
    }
    return stringResource(R.string.hero_last_played, listOfNotNull(whenText, duration, picture).joinToString(", "))
}

/**
 * The fixed primary slot, then Payloads, NOVA (when offered) and ⋯ More for a registered console; ⋯ alone for one this
 * TV is not registered on; Search again (and Receive from PC) while there is no console. Wake is the primary slot of a
 * console in standby (connecting does not wake it), and Play once the wake-up is sent; it never inserts itself
 * between the others.
 */
@Composable
private fun HeroActions(
    state: ConsolesUiState,
    hero: Console?,
    focus: BillboardFocus,
    openers: Openers,
    events: ConsolesEvents,
    onRegister: () -> Unit,
    onOpenForm: (FocusRequester) -> Unit,
    onOpenSheet: (String, FocusRequester) -> Unit,
    onReceiveFromPc: (() -> Unit)?,
    onOpenPayloads: (Console) -> Unit,
    onOpenNova: ((Console) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val registered = hero != null && state.isRegistered(hero.id)
    val slot = when {
        hero == null -> Slot.Add
        !registered -> Slot.Register
        hero.state == ConsoleState.Standby && state.selected?.wakeSent != true -> Slot.Wake
        else -> Slot.Play
    }
    val actions = buildList {
        if (hero == null) {
            add(Action(stringResource(R.string.consoles_search_again), OrbisIcons.Refresh, null, events::searchAgain))
            if (onReceiveFromPc != null) add(Action(stringResource(R.string.receive_from_pc), OrbisIcons.Laptop, null, onReceiveFromPc))
        } else {
            if (registered) {
                add(Action(stringResource(R.string.console_payloads), null, openers.requester(1), openers.open(1) { onOpenPayloads(hero) }))
                if (onOpenNova != null) add(Action(stringResource(R.string.console_nova), null, openers.requester(2), openers.open(2) { onOpenNova(hero) }))
            }
            add(Action(stringResource(R.string.hero_more), OrbisIcons.More, focus.more, { onOpenSheet(hero.id, focus.more) }, stringResource(R.string.hero_more_for, hero.name)))
        }
    }
    Row(
        modifier.focusRestorer(focus.primary).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OrbisButton(
            onClick = when (slot) {
                Slot.Play -> openers.open(0) { hero?.let(events::connect) }
                Slot.Wake -> events::wake
                Slot.Register -> onRegister
                Slot.Add -> { { onOpenForm(focus.primary) } }
            },
            modifier = Modifier.focusRequester(focus.primary).focusRequester(openers.requester(0)),
            primary = true,
            onLongClick = hero?.let { { onOpenSheet(it.id, focus.primary) } },
        ) {
            Icon(slot.icon, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            // A console's three labels are all laid out, the others invisible, so the slot keeps one width whatever the
            // console's state; Add (no console at all) is a state of its own.
            Box {
                (if (slot == Slot.Add) listOf(Slot.Add) else ConsoleSlots).forEach { s ->
                    val shown = s == slot
                    Text(
                        stringResource(s.label),
                        Modifier.alpha(if (shown) 1f else 0f).then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
                        maxLines = 1,
                    )
                }
            }
        }
        actions.forEach { action -> ActionButton(action) }
    }
}

@Composable
private fun ActionButton(action: Action) {
    var focused by remember { mutableStateOf(false) }
    val folded = action.description != null && !focused
    OrbisButton(
        onClick = action.onClick,
        modifier = Modifier
            .then(if (action.requester != null) Modifier.focusRequester(action.requester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .then(if (action.description != null) Modifier.semantics { contentDescription = action.description } else Modifier),
    ) {
        if (action.icon != null) Icon(action.icon, contentDescription = null, Modifier.size(20.dp))
        if (action.icon != null && !folded) Spacer(Modifier.width(10.dp))
        if (!folded) Text(action.label, maxLines = 1)
    }
}

/**
 * The consoles as 16:9 tiles, then Add by address, Search again and (when offered) Receive from PC. Keyed by console,
 * so a hero swap or a new console found keeps the focused tile. Down from the hero lands on the tile last focused
 * (else the hero's); the row does not wrap. Once the row has scrolled, the focused tile stays at the left keyline, and
 * the next tile always peeks at the right edge.
 */
@Composable
private fun TileRow(
    state: ConsolesUiState,
    hero: Console?,
    focus: BillboardFocus,
    edge: Dp,
    tileWidth: Dp,
    onTileFocus: (String?, Boolean) -> Unit,
    onRowLeft: () -> Unit,
    onOpen: (Console) -> Unit,
    onLongPress: (Console) -> Unit,
    onOpenForm: (FocusRequester) -> Unit,
    onSearch: () -> Unit,
    onReceiveFromPc: (() -> Unit)?,
) {
    val list = focus.row
    val density = LocalDensity.current
    val keyline = remember(density, edge) { with(density) { KeylineBringIntoView(edge.toPx(), edge.toPx()) { list.canScrollBackward } } }
    val atlas = ImageBitmap.imageResource(
        if (OrbisTheme.appearance.orbit == OrbitPalette.Indigo) R.drawable.orbit_indigo_tiles else R.drawable.orbit_graphite_tiles,
    )
    val scrim = ImageBitmap.imageResource(R.drawable.scrim_bottom)
    val tileHeight = tileWidth * 9f / 16f
    // The tiles' words show once the row has the focus (and is scrolled fully into view): peeking under the hero, the
    // row is art only, never words cut by the screen's edge.
    var inRow by remember { mutableStateOf(false) }
    val words by animateFloatAsState(if (inRow) 1f else 0f, tween(150), label = "tile words")
    val wordsAlpha = { words }
    CompositionLocalProvider(LocalBringIntoViewSpec provides keyline) {
        LazyRow(
            state = list,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    inRow = it.hasFocus
                    if (!it.hasFocus) onRowLeft()
                }
                .focusRestorer(focus.lastTile ?: hero?.let { focus.tile(it.id) } ?: FocusRequester.Default)
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = edge),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            items(state.consoles, key = { it.id }) { console ->
                ConsoleTile(
                    console = console,
                    isRegistered = state.isRegistered(console.id),
                    atlas = atlas,
                    scrim = scrim,
                    words = wordsAlpha,
                    onClick = { onOpen(console) },
                    onLongClick = { onLongPress(console) },
                    modifier = Modifier
                        .size(tileWidth, tileHeight)
                        .focusRequester(focus.tile(console.id))
                        .onFocusChanged {
                            if (it.isFocused) focus.lastTile = focus.tile(console.id)
                            onTileFocus(console.id, it.isFocused)
                        },
                )
            }
            item(key = "add") {
                UtilityTile(
                    OrbisIcons.Plus,
                    stringResource(R.string.consoles_add_by_address),
                    words = wordsAlpha,
                    onClick = { onOpenForm(focus.addTile) },
                    modifier = Modifier.size(tileWidth, tileHeight).focusRequester(focus.addTile).onFocusChanged {
                        if (it.isFocused) focus.lastTile = focus.addTile
                        onTileFocus(null, it.isFocused)
                    },
                )
            }
            item(key = "search") {
                UtilityTile(
                    OrbisIcons.Refresh,
                    stringResource(R.string.consoles_search_again),
                    words = wordsAlpha,
                    onClick = onSearch,
                    modifier = Modifier.size(tileWidth, tileHeight).onFocusChanged { onTileFocus(null, it.isFocused) },
                )
            }
            if (onReceiveFromPc != null) item(key = "receive") {
                UtilityTile(
                    OrbisIcons.Laptop,
                    stringResource(R.string.receive_from_pc),
                    words = wordsAlpha,
                    onClick = onReceiveFromPc,
                    modifier = Modifier.size(tileWidth, tileHeight).onFocusChanged { onTileFocus(null, it.isFocused) },
                )
            }
        }
    }
}

/**
 * A console: a frame of the Orbit world (one per console, from the palette's atlas), graded by state, under a bottom
 * scrim with the name in the display face and the state. Read out as "name, kind, state"; never the address.
 */
@Composable
private fun ConsoleTile(
    console: Console,
    isRegistered: Boolean,
    atlas: ImageBitmap,
    scrim: ImageBitmap,
    words: () -> Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OrbisTheme.colors
    val state = stringResource(console.state.labelRes())
    val description = stringResource(
        if (isRegistered) R.string.tile_description else R.string.tile_description_unregistered,
        console.name,
        console.kind,
        state,
    )
    OrbisCard(onClick = onClick, onLongClick = onLongClick, modifier = modifier.semantics { contentDescription = description }) {
        Box(Modifier.fillMaxSize().tileArt(atlas, scrim, frameOf(console.id), console.state, colors.warn))
        Column(Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = words() }.padding(12.dp).clearAndSetSemantics { this[OverArt] = true }) {
            Text(
                console.name,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = DisplayFamily, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(console.state.dotColor(colors), CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(state, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Text(console.kind, style = MaterialTheme.typography.labelSmall, color = colors.textMuted, maxLines = 1)
            }
        }
    }
}

/** A plain glass tile with a pictogram and a label: the row's own actions. */
@Composable
private fun UtilityTile(icon: ImageVector, label: String, words: () -> Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OrbisCard(onClick = onClick, modifier = modifier, color = OrbisTheme.colors.glass) {
        Column(
            Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, Modifier.size(40.dp))
            Text(label, Modifier.graphicsLayer { alpha = words() }, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A stable frame of the 4×2 atlas for each console. */
private fun frameOf(id: String) = Math.floorMod(id.lowercase().hashCode(), 8)

/** How much black and how much amber go over the art for a console in [state]. */
private fun grade(state: ConsoleState?): Pair<Float, Float> = when (state) {
    ConsoleState.Standby -> 0.25f to 0.06f
    ConsoleState.Unknown -> 0.6f to 0f
    else -> 0f to 0f
}

/** The atlas frame, graded by state (standby darker and a little amber, unknown mostly black), then the bottom scrim. */
private fun Modifier.tileArt(atlas: ImageBitmap, scrim: ImageBitmap, frame: Int, state: ConsoleState, amber: Color) = drawBehind {
    val fw = atlas.width / 4
    val fh = atlas.height / 2
    val w = size.width.roundToInt()
    val h = size.height.roundToInt()
    drawImage(atlas, IntOffset(frame % 4 * fw, frame / 4 * fh), IntSize(fw, fh), dstSize = IntSize(w, h))
    val (dim, warm) = grade(state)
    drawRect(Color.Black, alpha = dim)
    drawRect(amber, alpha = warm)
    val top = (h * 0.3f).roundToInt()
    drawImage(scrim, IntOffset.Zero, IntSize(scrim.width, scrim.height), IntOffset(0, top), IntSize(w, h - top))
}

internal fun ConsoleState.dotColor(c: OrbisColors) = when (this) {
    ConsoleState.Ready -> c.ok
    ConsoleState.Standby -> c.warn
    ConsoleState.Unknown -> c.textMuted
}

/**
 * ⋯ More: a sheet from the right over the dimmed billboard, the focus kept inside. Details first (the full name, kind,
 * address, registration and the PSN account it was made with: the only place the address shows), then Wake (in
 * standby) and "Forget on this TV" in red text; Forget asks first, naming the console, with Cancel focused.
 */
@Composable
internal fun ConsoleSheet(
    console: Console,
    state: ConsolesUiState,
    focus: BillboardFocus,
    onWake: () -> Unit,
    onRegister: () -> Unit,
    onAskForget: () -> Unit,
    onCancelForget: () -> Unit,
    onForget: () -> Unit,
) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val overscan = overscanPadding()
    val bar = LocalTopBar.current
    DisposableEffect(bar) {
        bar.covered = true
        onDispose { bar.covered = false }
    }
    val registered = state.isRegistered(console.id)
    val confirming = state.selected?.confirmingForget == true
    Box(
        Modifier
            .fillMaxSize()
            .bleed(overscan.calculateLeftPadding(LayoutDirection.Ltr), overscan.calculateBottomPadding(), overscan.calculateTopPadding())
            .semantics { this[Underlay] = listOf(SheetDim) }
            .background(SheetDim),
    ) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(SheetWidth)
                .raisedPanel(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 32.dp,
                    end = overscan.calculateRightPadding(LayoutDirection.Ltr) + 8.dp,
                    top = overscan.calculateTopPadding() + 32.dp,
                    bottom = overscan.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (confirming) {
                Text(stringResource(R.string.forget_question, console.name), style = type.headlineSmall)
                Text(stringResource(R.string.console_forget_explain), style = type.bodyMedium, color = colors.textMuted)
                Spacer(Modifier.height(4.dp))
                OrbisButton(onClick = onCancelForget, modifier = Modifier.focusRequester(focus.sheetCancel)) {
                    Text(stringResource(R.string.consoles_add_cancel))
                }
                OrbisButton(onClick = onForget, danger = true) { Text(stringResource(R.string.console_forget)) }
            } else {
                Text(stringResource(R.string.sheet_details), style = type.labelMedium, color = colors.textMuted)
                Text(console.name, style = type.headlineSmall)
                Text(stringResource(R.string.sheet_kind, console.kind), style = type.bodyMedium)
                Column {
                    Text(stringResource(R.string.sheet_address), style = type.labelSmall, color = colors.textMuted)
                    Text(console.address, style = type.bodyMedium.copy(fontFamily = MonoFamily, fontSize = 15.sp))
                }
                Text(stringResource(if (registered) R.string.sheet_registered else R.string.console_unregistered), style = type.bodyMedium)
                if (registered) state.accountOf(console.id)?.let { account ->
                    val saved = state.savedAccounts.firstOrNull { it.accountId == account } ?: PsnAccount(account, null)
                    Text(stringResource(R.string.sheet_account, accountLabel(saved)), style = type.bodyMedium)
                }
                Spacer(Modifier.height(12.dp))
                if (!registered) {
                    OrbisButton(onClick = onRegister, modifier = Modifier.focusRequester(focus.sheet)) { Text(stringResource(R.string.hero_register)) }
                } else {
                    val standby = console.state == ConsoleState.Standby
                    if (standby) {
                        OrbisButton(onClick = onWake, modifier = Modifier.focusRequester(focus.sheet)) {
                            Icon(OrbisIcons.Power, contentDescription = null, Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.console_wake))
                        }
                    }
                    OrbisButton(
                        onClick = onAskForget,
                        modifier = if (standby) Modifier else Modifier.focusRequester(focus.sheet),
                        danger = true,
                    ) { Text(stringResource(R.string.console_forget)) }
                }
            }
        }
    }
}

private val SheetWidth = 400.dp
private val TileGap = 16.dp

/**
 * A raised panel over the backdrop (the sheet, the registration steps): opaque #1C1C20, as the spec asks where there is
 * no scrim under it. Glass would let the bright rods through, and a resting button (glass on glass) and the red
 * Forget would fall under 7:1 there.
 */
internal fun Modifier.raisedPanel(shape: Shape) = semantics { this[Underlay] = listOf(PanelColor) }.background(PanelColor, shape)

private val PanelColor = PremiereColors.panel
private val SheetDim = Color.Black.copy(alpha = 0.6f)

/** Text over a tile's own art and scrim, not over the backdrop: ContrastTest leaves it to the screenshots. */
internal val OverArt = SemanticsPropertyKey<Boolean>("OverArt")


/**
 * Lays this out past its parent's margins: [side] wider on the left and the right, [bottom] taller below and [top]
 * above, so it reaches the screen's edges (the overscan margins the app shell keeps).
 */
private fun Modifier.bleed(side: Dp, bottom: Dp, top: Dp = 0.dp) = layout { measurable, constraints ->
    val s = side.roundToPx()
    val b = bottom.roundToPx()
    val t = top.roundToPx()
    val width = constraints.maxWidth + 2 * s
    val height = constraints.maxHeight + b + t
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-s, -t) }
}

/** Scrolls a focused control only as far as needed to keep it [top] and [bottom] px clear of the edges. */
@OptIn(ExperimentalFoundationApi::class)
private class MarginBringIntoView(private val top: Float, private val bottom: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val start = offset - top
        val end = offset + size - (containerSize - bottom)
        return when {
            start < 0 -> start
            end > 0 -> minOf(end, start)
            else -> 0f
        }
    }
}

/**
 * Keeps the row still while the focused tile is in view with room for the next one to peek; past that, or once the
 * row has scrolled ([scrolled]), it puts the focused tile at the left [keyline].
 */
@OptIn(ExperimentalFoundationApi::class)
private class KeylineBringIntoView(private val keyline: Float, private val peek: Float, private val scrolled: () -> Boolean) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < keyline || offset + size > containerSize - peek || scrolled() -> offset - keyline
        else -> 0f
    }
}
