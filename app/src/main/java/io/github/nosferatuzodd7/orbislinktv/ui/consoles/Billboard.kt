// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import android.graphics.BitmapFactory
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import io.github.nosferatuzodd7.orbislinktv.ui.theme.outlined
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asGroup
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.session.TilePicture
import io.github.nosferatuzodd7.orbislinktv.session.tilePicture
import io.github.nosferatuzodd7.orbislinktv.ui.theme.CautionHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.SceneView
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Scrims
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.LocalTextStyle
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.Resolution
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamSettings
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.VideoCodec
import io.github.nosferatuzodd7.orbislinktv.session.SettingSteps
import io.github.nosferatuzodd7.orbislinktv.ui.session.labelRes
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusEasing
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.TextStyle
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockDetect
import io.github.nosferatuzodd7.orbislinktv.store.storeOffered
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PillShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PrimaryMinWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Motion
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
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
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.PsnAccount
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import io.github.nosferatuzodd7.orbislinktv.ui.FocusedTop
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopBar
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopInset
import io.github.nosferatuzodd7.orbislinktv.ui.Openers
import io.github.nosferatuzodd7.orbislinktv.ui.ReportScroll
import io.github.nosferatuzodd7.orbislinktv.ui.focusGroupReading
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import io.github.nosferatuzodd7.orbislinktv.ui.rememberOpeners
import io.github.nosferatuzodd7.orbislinktv.ui.settings.accountLabel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DisplayFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DotLamp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.DotShape
import io.github.nosferatuzodd7.orbislinktv.ui.theme.LitBy
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PrimaryRoom
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Theme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbitPalette
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import io.github.nosferatuzodd7.orbislinktv.ui.theme.archivoDots
import io.github.nosferatuzodd7.orbislinktv.ui.theme.cautioned
import io.github.nosferatuzodd7.orbislinktv.ui.theme.corner
import io.github.nosferatuzodd7.orbislinktv.ui.theme.coverTint
import io.github.nosferatuzodd7.orbislinktv.ui.theme.display
import io.github.nosferatuzodd7.orbislinktv.ui.theme.dotPitch
import io.github.nosferatuzodd7.orbislinktv.ui.theme.fadeBottomEdge
import io.github.nosferatuzodd7.orbislinktv.ui.theme.figures
import io.github.nosferatuzodd7.orbislinktv.ui.theme.focusLook
import io.github.nosferatuzodd7.orbislinktv.ui.theme.inArchivo
import io.github.nosferatuzodd7.orbislinktv.ui.theme.largest
import io.github.nosferatuzodd7.orbislinktv.ui.theme.litBy
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import io.github.nosferatuzodd7.orbislinktv.ui.theme.naming
import io.github.nosferatuzodd7.orbislinktv.ui.theme.addressed
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.rememberDotLamp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.rememberFocused
import io.github.nosferatuzodd7.orbislinktv.ui.theme.square
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface

/** How long a tile keeps the focus before the hero follows it: passing over tiles swaps nothing. */
internal const val HERO_DEBOUNCE_MS = 250L
private const val HERO_SHOT_FADE_MS = 300

/** The billboard's focus targets that other parts of the screen send the focus back to. */
@Stable
internal class BillboardFocus {
    /** The hero's first action: Play, Wake and play, Register this TV or Add by address. Never moves, never changes size. */
    val primary = FocusRequester()
    val more = FocusRequester()
    /** The sheet's first control, and the forget confirmation's Cancel. */
    val sheet = FocusRequester()
    val sheetCancel = FocusRequester()
    /** The row's Add by address tile, which opens a page that replaces the billboard. */
    val addTile = FocusRequester()
    val searchTile = FocusRequester()
    val receiveTile = FocusRequester()
    /** Add by address as the hero's second action, after Search again when the search failed. */
    val heroAdd = FocusRequester()
    /** The sheet's Forget, where its confirmation's Back returns. */
    val sheetForget = FocusRequester()
    /** The sheet's Stream settings, where its second level's Back returns, and that level's first control. */
    val sheetStream = FocusRequester()
    val streamFirst = FocusRequester()
    /** The sheet's On another device, where its page's Back returns. */
    val sheetOthers = FocusRequester()
    /** Each console tile's bounds in the window (unclipped, so a tile peeking at the bottom keeps its shape) and its picture: where a launch grows from. */
    val tileRects = mutableMapOf<String, Rect>()
    val tileArt = mutableMapOf<String, ImageBitmap?>()
    /** The tile focused last: where the row sends the focus back when it is composed anew under a closing page. */
    var lastTile: FocusRequester? = null
    /** The card about OrbisLink for PC, and its details' Close. */
    val tip = FocusRequester()
    val tipClose = FocusRequester()
    /** Outlives the billboard while a page covers it, so the tile that opened the page is still there to return to. */
    val row = LazyListState()
    private val tiles = mutableMapOf<String, FocusRequester>()
    fun tile(id: String): FocusRequester = tiles.getOrPut(id) { FocusRequester() }
}

/** What the primary slot does now; every label is laid out at once so the slot keeps one width. */
private enum class Slot(val label: Int, val icon: ImageVector?) {
    Play(R.string.hero_play, OrbisIcons.Play),
    Wake(R.string.hero_wake_and_play, OrbisIcons.Power),
    Register(R.string.hero_register, OrbisIcons.Link),
    Add(R.string.consoles_add_by_address, OrbisIcons.Plus),
    Search(R.string.consoles_search_again, OrbisIcons.Refresh),
    // While a launch is in flight: no icon, and an indeterminate bar under the word. The first two are of a console that was asleep.
    Waking(R.string.hero_waking, null),
    GettingReady(R.string.hero_getting_ready, null),
    Connecting(R.string.hero_connecting, null),
    Cancelling(R.string.hero_cancelling, null),
}

/** Laid out together, so Play and the launch's words share one width, with Wake and play's on a console that sleeps; Register (a page of its own) does not widen them. */
private val ConsoleSlots = listOf(Slot.Play, Slot.Waking, Slot.GettingReady, Slot.Connecting, Slot.Cancelling, Slot.Wake)

/** A secondary action of the hero; drawn by position, so a hero swap reuses the button (and keeps its focus). */
private class Action(
    val label: String,
    val icon: ImageVector?,
    val requester: FocusRequester?,
    val onClick: () -> Unit,
    /** Folded to its icon until focused; read out as this. */
    val description: String? = null,
    /** Its icon alone, focused too. */
    val iconOnly: Boolean = false,
    /** One whose label changes is still the same button: it keeps the focus. */
    val id: String = label,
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
    onOpenTip: (() -> Unit)? = null,
    /** The Store and the trophies of an unlocked console; null: never offered. */
    onOpenStore: ((Console) -> Unit)? = null,
    onOpenTrophies: ((Console) -> Unit)? = null,
    previews: PreviewStore? = null,
    /** The hero's launch in flight, if any: the primary slot shows its progress and holds the focus; Back cancels it. */
    launching: Launching? = null,
    /** No gamepad is connected: while connecting, the hero says to turn one on. */
    noController: Boolean = false,
) {
    val launch = launching?.takeIf { it.consoleId == hero?.id }
    // After the screen's own Back handlers and the shell's: while connecting, Back cancels, never jumps to the top bar.
    BackHandler(enabled = launch != null) { events.cancelConnect() }
    val scroll = rememberScrollState()
    ReportScroll(scroll)
    val bar = LocalTopBar.current
    DisposableEffect(bar) { onDispose { bar.hideBelow = null; bar.hidesBackdrop = false } }
    val density = LocalDensity.current
    val overscan = overscanPadding()
    val edge = overscan.calculateLeftPadding(LayoutDirection.Ltr)
    val bottomEdge = overscan.calculateBottomPadding()
    val openers = rememberOpeners(6)

    var pendingHero by remember { mutableStateOf<String?>(null) }
    var focusedTile by remember { mutableStateOf<String?>(null) }
    val currentHero by rememberUpdatedState(hero?.id)
    LaunchedEffect(pendingHero) {
        val id = pendingHero ?: return@LaunchedEffect
        delay(HERO_DEBOUNCE_MS)
        if (id != currentHero) events.openConsole(id) else events.lookAgain(id)
    }
    // A focused control comes no closer than this to the top and the bottom edges (the bottom overscan, and room for a
    // tile's ring): the page moves only as far as it must, so the hero stays in view over the row.
    val vertical = remember(density, bottomEdge) {
        with(density) { MarginBringIntoView(top = 96.dp.toPx(), bottom = (bottomEdge + 20.dp).toPx()) }
    }
    val startOrMenu = Modifier.onPreviewKeyEvent { event ->
        if (event.key != Key.ButtonStart && event.key != Key.Menu) return@onPreviewKeyEvent false
        if (launch != null) return@onPreviewKeyEvent true // no sheet while connecting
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
    val graded = OrbisTheme.appearance.theme == Theme.Premiere // over a theme's own colours it is only mud
    val overscanTop = with(density) { overscan.calculateTopPadding().toPx() }
    // While loading: one slow sweep over every placeholder, none with the system's animations or the app's motion off.
    val shimmer = (state.loading || state.heroLoading) && remember { ValueAnimator.areAnimatorsEnabled() } && OrbisTheme.appearance.motion != Motion.Off
    val sweep = if (shimmer) {
        rememberInfiniteTransition(label = "shimmer").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "sweep")
    } else {
        null
    }
    // The bottom edge fades to black: the peeking row is never cut mid-glyph by the screen's edge.
    Box(
        Modifier
            .fillMaxSize()
            .bleed(edge, bottomEdge)
            .drawBehind {
                if (!graded) return@drawBehind
                // Up past the top overscan margin too, under the top bar.
                val whole = Size(size.width, size.height + overscanTop)
                if (dim > 0f) drawRect(Color.Black, Offset(0f, -overscanTop), whole, alpha = dim)
                if (warm > 0f) drawRect(amber, Offset(0f, -overscanTop), whole, alpha = warm)
            }
            .fadeBottomEdge()
            .then(startOrMenu),
    ) {
        // The hero's last screen played, when kept: under a black veil, the grade and the scrims again, up to the top.
        val heroShot = rememberPreview(hero?.let { previews?.snapshot(it.id) }, state.previews)
        LaunchedEffect(heroShot != null) {
            if (heroShot != null) delay(HERO_SHOT_FADE_MS.toLong())
            bar.hidesBackdrop = heroShot != null
        }
        Crossfade(heroShot, Modifier.matchParentSize(), animationSpec = tween(HERO_SHOT_FADE_MS), label = "hero snapshot") { shot ->
            if (shot != null) Box(Modifier.fillMaxSize().growUp(overscanTop)) {
                Image(shot, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        drawRect(Color.Black, alpha = SnapshotVeil)
                        if (dim > 0f) drawRect(Color.Black, alpha = dim)
                        if (warm > 0f) drawRect(amber, alpha = warm)
                    },
                )
                Scrims()
            }
        }
        val contentWidth = screenWidth - edge * 2
        // The actions sit at the same share of the height at every interface size; the hero's text grows upwards.
        val actionsTop = pageHeight * 0.583f
        val tileWidth = (contentWidth - TileGap * 3) / 4
        CompositionLocalProvider(LocalBringIntoViewSpec provides vertical) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(Modifier.padding(horizontal = edge).fillMaxWidth().heightIn(min = actionsTop - 24.dp)) {
                    // The theme's scene beside the text, from the top margin down to the actions and clear of the tabs at their longest; a last
                    // screen or a message of the Store's has the place to itself, and nothing burns or flowers beside a failure.
                    val look = OrbisTheme.appearance
                    val failed = state.searchError != null || state.selected?.error != null || state.selected?.ended is SessionState.Failed
                    if (look.scene && heroShot == null && storeBanner == null && !failed) SceneView(
                        look.theme,
                        covered = bar.covered || launching != null,
                        Modifier.matchParentSize().padding(start = screenWidth * 0.61f + 16.dp - edge, end = 60.dp),
                    )
                    Column(Modifier.align(Alignment.BottomStart).keepFocusIn(storeBanner != null, focus.primary), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        storeBanner?.let { Box(Modifier.padding(top = LocalTopInset.current)) { it() } }
                        Crossfade(state.heroLoading, animationSpec = tween(150), label = "hero loading") { loading ->
                            if (loading) HeroSkeleton(screenWidth, sweep) else HeroText(state, hero, lastSession, maxWidth = screenWidth * 0.46f, previews, launch, noController)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Crossfade(state.loading, animationSpec = tween(150), label = "actions loading") { loading ->
                if (loading) {
                    Placeholder(Modifier.padding(horizontal = edge).size(PrimaryMinWidth, FocusTargetHeight).testTag(LOADING_TAG), MaterialTheme.shapes.small, sweep)
                } else HeroActions(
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
                    onOpenStore = onOpenStore,
                    onOpenTrophies = onOpenTrophies,
                    launch = launch,
                    modifier = Modifier
                        .padding(horizontal = edge)
                        // The bar steps aside below the actions: from where the focus is, never from where it has been.
                        .onGloballyPositioned { bar.hideBelow = it.boundsInRoot().bottom }
                        // Back in the hero, the page is at its top again, so the bar's state depends on the focus alone.
                        .showsPageTop(scroll),
                )
                }
                Crossfade(state.loading, animationSpec = tween(150), label = "row loading") { loading ->
                if (loading) {
                    Row(
                        // Where the real tiles start: below the 32 dp gap, the row's title and its 12 dp.
                        Modifier
                            .padding(start = edge, top = 44.dp + with(density) { MaterialTheme.typography.headlineSmall.lineHeight.toDp() })
                            .testTag(LOADING_TAG)
                            .semantics { hideFromAccessibility() },
                        horizontalArrangement = Arrangement.spacedBy(TileGap),
                    ) {
                        repeat(3) { Placeholder(Modifier.size(tileWidth, tileWidth * 9f / 16f), MaterialTheme.shapes.medium, sweep) }
                    }
                } else if (state.consoles.isNotEmpty()) Column {
                    Spacer(Modifier.height(32.dp))
                    Text(
                        stringResource(R.string.consoles_title),
                        Modifier.padding(horizontal = edge),
                        style = MaterialTheme.typography.headlineSmall.asGroup(),
                    )
                    Spacer(Modifier.height(12.dp))
                    TileRow(
                        state = state,
                        hero = hero,
                        focus = focus,
                        edge = edge,
                        tileWidth = tileWidth,
                        previews = previews,
                        onTileFocus = { id, focused ->
                            if (focused) {
                                events.searchSeen()
                                focusedTile = id
                                pendingHero = id // a utility tile (null) cancels a console passed over on the way
                            } else if (focusedTile == id) {
                                focusedTile = null
                            }
                        },
                        onRowLeft = { pendingHero = null; events.searchSeen() },
                        onOpen = { console ->
                            if (console.id != hero?.id) events.openConsole(console.id)
                            // The hero's row restores its last focus (More) on a request from outside; the second lands.
                            repeat(2) { focus.primary.requestFocus() }
                        },
                        onLongPress = { console -> onOpenSheet(console.id, focus.tile(console.id)) },
                        onOpenForm = onOpenForm,
                        onSearch = events::searchAgain,
                        // A page: Back from it returns to the tile, as Payloads' does to its button.
                        // shortcut: the row's scroll is not saved across the page, so with the tile past the first screen
                        // of tiles Back lands on the hero instead; save focus.row's state if that matters.
                        onReceiveFromPc = onReceiveFromPc?.let { openers.open(3, it) },
                        receiveOpener = openers.requester(3),
                    )
                }
                }
                // The tip about the PC app, below the fold: only Down from the row reaches it; Up and Back go back to the
                // tile focused last. Never while loading, with no console or in an error state.
                val tip = onOpenTip != null && OrbisTheme.appearance.siblingTip && !state.loading && state.consoles.isNotEmpty() &&
                    state.searchError == null && state.storeError == null
                var tipFocused by remember { mutableStateOf(false) }
                BackHandler(enabled = tipFocused) { (focus.lastTile ?: focus.primary).requestFocus() }
                // Hidden while focused (a search that failed): the focus goes back to the row, not out with the card.
                LaunchedEffect(tip) { if (!tip && tipFocused) (focus.lastTile ?: focus.primary).requestFocus() }
                AnimatedVisibility(tip, enter = fadeIn(tween(150)), exit = shrinkVertically(tween(200)) + fadeOut(tween(200))) {
                    PcTipCard(
                        onClick = { onOpenTip?.invoke() },
                        modifier = Modifier
                            .padding(start = edge, end = edge, top = 32.dp)
                            .focusRequester(focus.tip)
                            .focusProperties {
                                up = focus.lastTile ?: FocusRequester.Default
                                down = FocusRequester.Cancel
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                            }
                            .onFocusChanged { tipFocused = it.isFocused },
                    )
                }
                Spacer(Modifier.height(bottomEdge + 24.dp))
            }
        }
    }
}

/** The hero's text: a cross-fade between consoles (or the searching, empty and error states), bottom-aligned. */
@Composable
private fun HeroText(
    state: ConsolesUiState,
    hero: Console?,
    lastSession: (String) -> LastSession?,
    maxWidth: Dp,
    previews: PreviewStore?,
    launch: Launching?,
    noController: Boolean,
) {
    val busy = launch != null
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    StateAnnouncer(hero, hero?.let(state::label))
    SearchAnnouncer(searchTold(state))
    // Outside the cross-fade: from one console to the next only the dots that differ change.
    val lamp = rememberDotLamp(LocalTopBar.current.covered)
    val connecting = busy && !launch.cancelling
    LaunchedEffect(connecting) { if (connecting) { delay(CONNECTING_LIGHT_MS); lamp.pass() } }
    AnimatedContent(
        targetState = hero?.id,
        modifier = Modifier.litBy(lamp),
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) using null },
        contentAlignment = Alignment.BottomStart,
        label = "hero",
    ) { id ->
        val console = state.consoles.firstOrNull { it.id == id }
        // About the left scrim's width: a long name steps down to 44 and 36 sp before it runs past it.
        Column(Modifier.widthIn(max = maxWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (console == null) {
                val (title, hint) = when {
                    state.isSearching -> R.string.hero_searching to null
                    state.searchError != null -> state.searchError.messageRes() to R.string.hero_error_hint
                    else -> R.string.consoles_empty to R.string.hero_empty_hint
                }
                // Never larger than a console's name: from 44 sp. An error carries its alert sign, not only its colour.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!state.isSearching && state.searchError != null) {
                        Icon(OrbisIcons.themed(OrbisIcons.Alert), contentDescription = null, Modifier.size(28.dp), tint = colors.error)
                        Spacer(Modifier.width(12.dp))
                    }
                    HeroName(stringResource(title), lamp, light = null, current = id == hero?.id, steps = HeroSteps.drop(1))
                }
                hint?.let { Text(stringResource(it), Modifier.widthIn(max = 560.dp), style = type.bodyLarge, color = colors.textMuted) }
            } else {
                val selected = state.selected?.takeIf { it.consoleId == console.id }
                // How the last session ended: the latest thing that happened, so it comes before the other messages.
                val ended = selected?.ended?.takeIf { !busy }
                // A Play left after its wake-up went out: the console is not put back to rest.
                val leftOn = when {
                    selected?.wokenToPlay != true -> null
                    console.state == ConsoleState.Ready -> R.string.session_left_on
                    selected.wakeSent -> R.string.session_left_turning_on
                    else -> null
                }
                val closed = (selected?.closed ?: leftOn)?.takeIf { !busy && ended == null && selected?.error == null }
                val large = OrbisTheme.uiSize.factor * LocalDensity.current.fontScale > 1f
                val connectingLine = connectingLine(launch, console.state == ConsoleState.Ready, noController)
                val message = ended != null || closed != null || (large && connectingLine != null) || (!busy && (selected?.error != null || selected?.wakeSent == true))
                HeroMeta(console, state.isRegistered(console.id), state.unlocks[console.id])
                // While it connects never at its strongest, so the light that crosses it shows. Where everything is larger, a
                // name of two lines and a message do not fit: it steps down to one line, if it can.
                HeroName(
                    console.name,
                    lamp,
                    console.state.light().coerceAtMost(if (connecting) ConsoleState.Standby.light() else 1f),
                    current = id == hero?.id,
                    lines = if (message && large) 1 else 2,
                )
                // A message is newer than the running game and the last session: their lines give it room, so a long name,
                // a game and a message still keep the hero under the top bar. Only around a line there is: an empty one
                // would still take the column's 8 dp gap.
                val enter = expandVertically(tween(150)) + fadeIn(tween(150))
                val exit = shrinkVertically(tween(150)) + fadeOut(tween(150))
                if (!console.runningAppName.isNullOrBlank()) {
                    AnimatedVisibility(!message, enter = enter, exit = exit) { RunningGame(console, gameIcon(console, state, previews)) }
                }
                lastSession(console.id)?.let {
                    AnimatedVisibility(!message, enter = enter, exit = exit) {
                        Text(lastPlayed(it, System.currentTimeMillis()), style = type.bodyLarge, color = colors.textMuted)
                    }
                }
                EndedMessage(ended)
                HeroMessage(closed, 0) {
                    Text(stringResource(it), Modifier.widthIn(max = 560.dp), style = type.bodyLarge)
                }
                ConnectingLine(connectingLine)
                if (ended == null && closed == null && !busy) when {
                    selected?.error != null -> ErrorText(selected.error.message(address = state.label(console)))
                    selected?.wakeSent == true -> Text(
                        stringResource(R.string.console_wake_sent),
                        Modifier.widthIn(max = 560.dp),
                        style = type.bodyLarge,
                    )
                    selected?.isBusy == true && !state.isRegistered(console.id) -> Text(stringResource(R.string.register_in_progress))
                }
            }
        }
    }
}

/**
 * Why the last session ended, where the hero shows its other messages: an error with its red dot, an ending that is not
 * one (the console turned off, the app left the screen) as plain text. It makes room upwards over 200 ms, so the action
 * row never moves, and TalkBack reads it once while the focus stays on Play.
 */
@Composable
private fun EndedMessage(ended: SessionState?) {
    // After the button's shake has started (150 ms); back from the stream, once its black has faded (250 ms).
    var fresh by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(250); fresh = false }
    HeroMessage(ended, if (fresh) 250 else 150) { shown ->
        when (shown) {
            is SessionState.Failed -> ErrorText(stringResource(shown.error.labelRes()), Modifier.widthIn(max = 560.dp))
            is SessionState.Disconnected -> shown.reason.labelRes()?.let {
                Text(stringResource(it), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyLarge)
            }
            else -> Unit
        }
    }
}

/**
 * While connecting, one muted line in the same slot: to turn a controller on when none is connected, and after 6 s that
 * Back cancels (Left, Right and Down do nothing meanwhile), with the step it is at ([awake]: the console is on); the
 * connection has its own 6 s after a wake. Nothing while cancelling.
 */
@Composable
private fun connectingLine(launch: Launching?, awake: Boolean, noController: Boolean): Int? {
    val connecting = launch != null && !launch.cancelling
    val stalled by produceState(false, connecting, launch?.waiting) {
        value = false
        if (connecting) {
            delay(STILL_CONNECTING_MS)
            value = true
        }
    }
    return when {
        !connecting -> null
        stalled && launch?.waiting == true -> if (awake) R.string.session_still_getting_ready else R.string.session_still_waking
        stalled -> R.string.session_still_connecting
        noController -> R.string.session_connect_no_controller
        else -> null
    }
}

@Composable
private fun ConnectingLine(line: Int?) = HeroMessage(line, 80) { id ->
    Crossfade(id, animationSpec = tween(150), label = "connecting line") {
        Text(stringResource(it), Modifier.widthIn(max = 560.dp), style = MaterialTheme.typography.bodyLarge, color = OrbisTheme.colors.textMuted)
    }
}

private const val STILL_CONNECTING_MS = 6_000L

/**
 * One of the hero's messages: it makes room upwards over 200 ms after [delayMs] (out in 150 ms), so the action row never
 * moves, and TalkBack reads it once while the focus stays where it is. Cuts with the system's animations off.
 */
@Composable
private fun <T : Any> HeroMessage(value: T?, delayMs: Int, content: @Composable (T) -> Unit) {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    AnimatedVisibility(
        value != null,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        enter = if (motion) expandVertically(tween(200, delayMs, FocusEasing), expandFrom = Alignment.Bottom) + fadeIn(tween(200, delayMs, FocusEasing)) else EnterTransition.None,
        exit = if (motion) shrinkVertically(tween(150), shrinkTowards = Alignment.Bottom) + fadeOut(tween(150)) else ExitTransition.None,
    ) {
        @Suppress("UNCHECKED_CAST")
        (last[0] as T?)?.let { content(it) }
    }
}

/** Tagged on each placeholder group while the consoles load, for tests. */
internal const val LOADING_TAG = "billboard-loading"

/**
 * The hero's shape while the consoles load: the meta line's chips, the name (56 sp tall, 40% of the width) and the
 * last-session line, bottom-aligned like [HeroText]. Read out as the search under way; never focusable.
 */
@Composable
private fun HeroSkeleton(screenWidth: Dp, sweep: State<Float>?) {
    val type = MaterialTheme.typography
    val searching = stringResource(R.string.hero_searching)
    val density = LocalDensity.current
    val (line, name) = with(density) { type.bodyLarge.fontSize.toDp() to type.displayLarge.fontSize.toDp() }
    Column(
        Modifier.testTag(LOADING_TAG).clearAndSetSemantics { contentDescription = searching },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(96.dp, 120.dp, 72.dp, 136.dp).forEach { Placeholder(Modifier.size(it, line), PillShape, sweep) }
        }
        Placeholder(Modifier.size(screenWidth * 0.4f, name), MaterialTheme.shapes.small, sweep)
        Placeholder(Modifier.size(screenWidth * 0.22f, line), PillShape, sweep)
    }
}

/**
 * One placeholder, a little darker than a panel. [sweep] (0..1, or null for none) is a soft light band crossing the whole
 * window, so every placeholder shows the same single shimmer at its own place.
 */
@Composable
private fun Placeholder(modifier: Modifier, shape: Shape, sweep: State<Float>?) {
    val tone = OrbisTheme.colors.run { if (own) PlaceholderTone else tag }
    val window = LocalWindowInfo.current.containerSize.width.toFloat()
    val left = remember { floatArrayOf(0f) }
    Box(
        modifier
            .onGloballyPositioned { left[0] = it.positionInWindow().x }
            .clip(shape)
            .drawBehind {
                drawRect(tone)
                val at = sweep?.value ?: return@drawBehind
                val band = window * 0.3f
                val centre = -band + at * (window + 2 * band) - left[0]
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, ShimmerLight, Color.Transparent), centre - band / 2, centre + band / 2))
            },
    )
}

// Quieter than a panel: a projector or a bright TV turns the panel tone near white on a dark page.
private val PlaceholderTone = Color.White.copy(alpha = 0.14f)
private val ShimmerLight = Color.White.copy(alpha = 0.06f)

/**
 * The hero's state for TalkBack, outside the cross-fade: a polite live region that speaks only when the same console's
 * state changes (it woke, it went to rest), never because the hero swapped to another console.
 */
@Composable
private fun StateAnnouncer(hero: Console?, name: String?) {
    val label = hero?.let { stringResource(it.state.labelRes()) }
    var announced by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Pair<String, ConsoleState>?>(null) }
    LaunchedEffect(hero?.id, hero?.state) {
        val now = hero?.let { it.id to it.state }
        if (now != null && last?.first == now.first && last?.second != now.second) announced = "$name, $label"
        last = now
    }
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; if (announced.isNotEmpty()) contentDescription = announced; this[StateAnnouncement] = announced })
}

/** How the search the person asked for goes, or what came of it, in a few words; null when there is none to tell of. */
@Composable
private fun searchTold(state: ConsolesUiState): String? = when {
    !state.searchTold -> null
    state.isSearching -> stringResource(R.string.search_running)
    state.searchError != null -> stringResource(R.string.search_failed)
    state.found == 0 -> stringResource(R.string.search_nothing_new)
    else -> pluralStringResource(R.plurals.search_found, state.found, state.found)
}

/** [searchTold], for TalkBack. */
@Composable
private fun SearchAnnouncer(told: String?) =
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; if (told != null) contentDescription = told; this[SearchAnnouncement] = told.orEmpty() })

internal val SearchAnnouncement = SemanticsPropertyKey<String>("SearchAnnouncement")

/** The pictogram of one of the row's own tiles, for tests. */
internal val TileIcon = SemanticsPropertyKey<ImageVector>("TileIcon")

/** What the hero's live region last said, for tests. */
internal val StateAnnouncement = SemanticsPropertyKey<String>("StateAnnouncement")

/**
 * The hero's name in the display face: 56 sp, stepping down to 44 and 36 to fit in two lines, then cut with an
 * ellipsis (the full name is in the sheet and read out). It ignores the system's larger font: it is big already, and
 * stepping down keeps it to two lines. With a [light] the letters are dots of that strength, shown by [lamp] in the
 * place of the text, which stays there to be measured and read out; at 36 sp, on a small panel, or with a letter Archivo
 * has not, ordinary type. Only the [current] name of a cross-fade speaks to the lamp.
 */
@Composable
private fun HeroName(name: String, lamp: DotLamp, light: Float?, current: Boolean, steps: List<Float> = HeroSteps, lines: Int = 2) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1f))) {
        val measurer = rememberTextMeasurer()
        val base = MaterialTheme.typography.displayLarge
        BoxWithConstraints {
            val width = constraints.maxWidth
            val (style, layout) = remember(name, width, base, steps, lines, measurer) {
                val tries = steps.asSequence().map { base.copy(fontSize = base.fontSize * it, lineHeight = base.lineHeight * it) }
                    .map { it to measurer.measure(name, it, maxLines = lines, constraints = Constraints(maxWidth = width)) }
                tries.firstOrNull { !it.second.hasVisualOverflow } ?: tries.last()
            }
            val size = with(LocalDensity.current) { style.fontSize.toPx() }
            val pitch = if (light != null && base.fontFamily == DisplayFamily && style.fontSize > base.fontSize * steps.last() && inArchivo(name)) dotPitch(size) else null
            val resources = LocalResources.current
            val place = remember { mutableStateOf(Offset.Unspecified) }
            // Not [layout]: measured again for a message, the same name in the same place is no change of its dots.
            LaunchedEffect(current, name, style, width, layout.lineCount, pitch, light) {
                if (!current) return@LaunchedEffect
                if (pitch == null || light == null) lamp.clear() else lamp.write(pitch, light, place) {
                    List(layout.lineCount) { line ->
                        val up = ((layout.lastBaseline - layout.getLineBaseline(line)) / pitch).roundToInt()
                        archivoDots(resources, name.substring(layout.getLineStart(line), layout.getLineEnd(line, visibleEnd = true)), size, pitch).map { it.copy(row = it.row - up) }
                    }.flatten()
                }
            }
            Text(
                name,
                Modifier
                    .semantics { heading(); if (pitch != null) this[LitBy] = lamp }
                    .onGloballyPositioned { at -> lamp.room?.let { place.value = it.localPositionOf(at, Offset(0f, layout.lastBaseline)) } }
                    .drawWithContent { if (pitch == null) drawContent() },
                style = style,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The strength of the light of a console's name; the word beside its dot says the state. The weakest still reads from the sofa. */
internal fun ConsoleState.light() = when (this) {
    ConsoleState.Ready -> 1f
    ConsoleState.Standby -> 0.88f
    ConsoleState.Unknown -> 0.74f
}

/** After Play, the name's light goes down first; then one light crosses it. */
private const val CONNECTING_LIGHT_MS = 600L

private val HeroSteps = listOf(1f, 44f / 56f, 36f / 56f)

/**
 * The hero's meta line, 24 dp apart and no dots: the state (dot and word), "Not registered", the unlock (when the
 * probe has told), the kind and the address, read out in that order. Too wide (a long translation, Large), the kind
 * goes first; the address always stays. Not focusable.
 */
@Composable
internal fun HeroMeta(console: Console, isRegistered: Boolean, unlock: Unlock?) {
    val colors = OrbisTheme.colors
    val style = MaterialTheme.typography.bodyLarge
    MetaLine(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(console.state.dotColor(colors), DotShape))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(console.state.labelRes()), style = style.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
        }
        if (!isRegistered) Text(stringResource(R.string.console_unregistered), style = style, color = colors.textMuted, maxLines = 1)
        UnlockLabel(unlock, style)
        Text(console.kind, Modifier.layoutId(KIND), style = style, color = colors.textMuted, maxLines = 1)
        Text(console.address, style = style.figures().copied(), color = colors.textMuted, maxLines = 1)
    }
}

/** Unlocked: the open padlock and "GoldHEN 2.4b18" in white; Remote Play only, once the probe failed: the pad, muted. */
@Composable
private fun UnlockLabel(unlock: Unlock?, style: TextStyle) {
    val colors = OrbisTheme.colors
    val (icon, text, color) = when (unlock) {
        is Unlock.Hen -> Triple(OrbisIcons.LockOpen, listOfNotNull(unlock.name, unlock.version).joinToString(" "), colors.text)
        Unlock.RemotePlayOnly -> Triple(OrbisIcons.Gamepad, stringResource(R.string.unlock_remote_play_only), colors.textMuted)
        null -> return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = if (unlock is Unlock.Hen) colors.hen.takeOrElse { color } else color)
        Spacer(Modifier.width(8.dp))
        Text(text, style = style, color = color, maxLines = 1)
    }
}

private const val KIND = "kind"

/** Children in a row [gap] apart; when they do not fit, the one with layoutId [KIND] is left out, then they wrap. */
@Composable
private fun MetaLine(modifier: Modifier = Modifier, gap: Dp = 24.dp, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val g = gap.roundToPx()
        val max = constraints.maxWidth
        val all = measurables.map { it to it.measure(Constraints(maxWidth = max)) }
        val fits = all.sumOf { it.second.width } + g * (all.size - 1) <= max
        val shown = if (fits) all.map { it.second } else all.filter { it.first.layoutId != KIND }.map { it.second }
        val lines = mutableListOf(mutableListOf<androidx.compose.ui.layout.Placeable>())
        var x = 0
        for (p in shown) {
            if (lines.last().isNotEmpty() && x + g + p.width > max) { lines += mutableListOf<androidx.compose.ui.layout.Placeable>(); x = 0 }
            x += (if (lines.last().isEmpty()) 0 else g) + p.width
            lines.last() += p
        }
        val heights = lines.map { line -> line.maxOfOrNull { it.height } ?: 0 }
        val lineGap = 4.dp.roundToPx()
        val width = lines.maxOf { line -> line.sumOf { it.width } + g * (line.size - 1).coerceAtLeast(0) }.coerceAtMost(max)
        layout(width, heights.sum() + lineGap * (lines.size - 1)) {
            var y = 0
            lines.forEachIndexed { i, line ->
                var px = 0
                line.forEach { p -> p.place(px, y + (heights[i] - p.height) / 2); px += p.width + g }
                y += heights[i] + lineGap
            }
        }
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
 * The fixed primary slot, then Payloads, NOVA or what sends it (when offered) and ⋯ More for a registered console; ⋯ alone for one this
 * TV is not registered on; Search again (and Receive from PC) while there is no console. Wake and play is the primary slot
 * of a console in standby, and Play once the wake-up is sent; it never inserts itself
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
    onOpenStore: ((Console) -> Unit)?,
    onOpenTrophies: ((Console) -> Unit)?,
    launch: Launching?,
    modifier: Modifier = Modifier,
) {
    val registered = hero != null && state.isRegistered(hero.id)
    val busy = launch != null
    val slot = when {
        launch?.cancelling == true -> Slot.Cancelling
        launch?.waiting == true -> if (hero?.state == ConsoleState.Ready) Slot.GettingReady else Slot.Waking
        busy -> Slot.Connecting
        // A failed search: search again first, adding by address second.
        hero == null && state.searchError != null -> Slot.Search
        hero == null -> Slot.Add
        !registered -> Slot.Register
        hero.state == ConsoleState.Standby && state.selected?.wakeSent != true -> Slot.Wake
        else -> Slot.Play
    }
    // What sends NOVA has a long name. Where the row has no room for it (beside the Store or the trophies at Large, both at
    // Medium with larger text) it gives up More's word, some of its buttons' sides and Payloads' padlock, which the line over the name has too.
    val density = LocalDensity.current
    val sends = onOpenNova != null && hero != null && hero.id !in state.novaRuns
    val store = onOpenStore != null && hero != null && storeOffered(hero, state.unlocks[hero.id])
    val trophies = onOpenTrophies?.takeIf { hero != null && state.trophiesOffered(hero) }
    val tight = registered && sends && when (OrbisTheme.uiSize) {
        UiSize.Small -> false
        UiSize.Medium -> trophies != null && density.fontScale > 1.1f
        UiSize.Large -> store || trophies != null
    }
    val actions = buildList {
        if (hero == null) {
            if (slot == Slot.Search) add(Action(stringResource(R.string.consoles_add_by_address), OrbisIcons.Plus, focus.heroAdd, { onOpenForm(focus.heroAdd) }))
            else add(Action(stringResource(R.string.consoles_search_again), OrbisIcons.Refresh, null, events::searchAgain))
            if (onReceiveFromPc != null) add(Action(stringResource(R.string.receive_from_pc), OrbisIcons.Laptop, openers.requester(3), openers.open(3, onReceiveFromPc)))
        } else {
            if (registered) {
                // The open padlock once the probe found an enabler and its FTP server: what Payloads needs.
                val unlocked = (state.unlocks[hero.id] as? Unlock.Hen)?.ftpSilent == false
                add(Action(stringResource(R.string.console_payloads), if (unlocked && !tight) OrbisIcons.LockOpen else null, openers.requester(1), openers.open(1) { onOpenPayloads(hero) }))
                if (onOpenNova != null) add(Action(stringResource(if (sends) R.string.nova_connect else R.string.console_nova), null, openers.requester(2), openers.open(2) { onOpenNova(hero) }, id = "nova"))
            }
            // Only while the last probe says the Store can do something there: gone when the console is no longer unlocked.
            if (store) add(Action(stringResource(R.string.console_store), null, openers.requester(4), openers.open(4) { onOpenStore(hero) }))
            if (trophies != null) add(Action(stringResource(R.string.console_trophies), null, openers.requester(5), openers.open(5) { trophies(hero) }))
            // With this many actions More's word would run past the screen's edge at Large: it stays its icon, focused too.
            add(Action(stringResource(R.string.hero_more), OrbisIcons.More, focus.more, { onOpenSheet(hero.id, focus.more) }, stringResource(R.string.hero_more_for, state.label(hero)), iconOnly = trophies != null || tight))
        }
    }
    // A row this long reaches past the left scrim, over the backdrop's bright part: opaque there, as the sheet.
    val fill = if (actions.size > 3 && OrbisTheme.appearance.theme == Theme.Premiere) OrbisTheme.colors.panel else OrbisTheme.colors.glass
    // The focused action: a search that ends can turn it into another under the focus (Search again into
    // Payloads) or take it away (Receive from PC). The focus then goes to the primary slot, not out of the screen.
    var focusedAction by remember { mutableStateOf<String?>(null) }
    val hadFocus = focusedAction // read while composing the change, before it removes anything
    LaunchedEffect(actions.map { it.id }) { if (hadFocus != null && actions.none { it.id == hadFocus }) focus.primary.requestFocus() }
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    // A launch that failed settles back to Play with a short shake; one the user cancelled does not.
    val nudge = remember { Animatable(0f) }
    val previousSlot = remember { arrayOf(slot) }
    // While it waits for a console there is nothing to close: a Back ends it with no "Cancelling…" in between.
    val failed by rememberUpdatedState(state.selected?.ended != null || state.selected?.error != null || state.storeError != null)
    LaunchedEffect(slot) {
        val was = previousSlot[0]
        previousSlot[0] = slot
        if (was in setOf(Slot.Waking, Slot.GettingReady, Slot.Connecting) && !busy && motion) {
            delay(120) // once Play has replaced "Connecting…": the action shakes, not a word in mid-fade
            if (was == Slot.Connecting || failed) nudge.animateTo(0f, keyframes { durationMillis = 280; -8f at 50; 6f at 110; -4f at 170; 2f at 220 })
        }
    }
    // Spoken when it changes (a changed description on the focused button may not be).
    val progress = when {
        hero == null || !busy -> null
        launch?.cancelling == true -> stringResource(R.string.session_cancelling)
        slot == Slot.Waking -> stringResource(R.string.session_waking, state.label(hero))
        slot == Slot.GettingReady -> stringResource(R.string.session_getting_ready, state.label(hero))
        else -> stringResource(R.string.session_connecting, state.label(hero))
    }
    val busyT by animateFloatAsState(if (busy) 1f else 0f, if (motion) tween(150) else snap(), label = "busy")
    // Six actions at Large with the system's larger text would squeeze the last one out of the row (the English words,
    // the longest, are 74 px too wide at 1.3): there the text is Large's own and hardly more (no more when tight). At Medium 1.3 fits.
    val text = if (actions.size > 4 && OrbisTheme.uiSize == UiSize.Large) minOf(density.fontScale, if (tight) 1f else 1.05f) else density.fontScale
    CompositionLocalProvider(LocalDensity provides Density(density.density, text)) {
        Row(
            modifier.focusRestorer(focus.primary).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrbisButton(
                onClick = when (slot) {
                    Slot.Play, Slot.Wake -> openers.open(0) { hero?.let { events.connect(it, focus.tileRects[it.id], focus.tileArt[it.id]) } }
                    Slot.Register -> onRegister
                    Slot.Add -> { { onOpenForm(focus.primary) } }
                    Slot.Search -> events::searchAgain
                    // Stays enabled while connecting: a disabled button would drop the focus. A press does nothing.
                    Slot.Waking, Slot.GettingReady, Slot.Connecting, Slot.Cancelling -> { {} }
                },
                modifier = Modifier
                    .focusRequester(focus.primary)
                    .focusRequester(openers.requester(0))
                    .graphicsLayer { translationX = nudge.value.dp.toPx() }
                    // The progress, its console and its cancel (Back) stay in one place: no move leaves the button meanwhile.
                    .focusProperties {
                        if (busy) {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        }
                    }
                    .then(
                        if (progress != null) {
                            Modifier.semantics {
                                stateDescription = progress
                                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                            }
                        } else {
                            Modifier
                        },
                    ),
                primary = true,
                resting = fill,
                onLongClick = hero?.takeIf { !busy }?.let { { onOpenSheet(it.id, focus.primary) } },
            ) {
                // Play and the launch's words are all laid out, the others invisible, so the slot keeps one width between them,
                // with Wake and play's while the console sleeps (awake, a row of six has no room for it); icon and label
                // centred in it, cross-faded in 150 ms. Register, Add and Search are states of their own; none goes past 240 dp.
                Box(Modifier.widthIn(min = PrimaryMinWidth - 40.dp, max = 200.dp), contentAlignment = Alignment.Center) {
                    val group = if (slot !in ConsoleSlots) listOf(slot) else if (hero?.state == ConsoleState.Standby) ConsoleSlots else ConsoleSlots - Slot.Wake
                    group.forEach { s ->
                        val shown = s == slot
                        val alpha by animateFloatAsState(if (shown) 1f else 0f, if (motion) tween(150) else snap(), label = "slot label")
                        Row(
                            // The words rise 3 dp over the bar, with it.
                            Modifier.graphicsLayer { this.alpha = alpha; translationY = if (motion) -3.dp.toPx() * busyT else 0f }
                                .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (s.icon != null) {
                                Icon(s.icon, contentDescription = null, Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(stringResource(s.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // Information, not decoration: only the system's "Remove animations" takes it away (the word says it all).
                    if (slot in ConsoleSlots && motion && busyT > 0f) {
                        val sweep = rememberInfiniteTransition(label = "connecting").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "bar")
                        Spacer(Modifier.matchParentSize().graphicsLayer { this.alpha = busyT }.progressBar(LocalContentColor.current, sweep, square))
                    }
                }
            }
            PrimaryRoom()
            // While connecting the focus cannot reach them: they step back, so a press at them is not expected to work.
            val dim by animateFloatAsState(if (busy) 0.4f else 1f, if (motion) tween(150) else snap(), label = "actions")
            actions.forEach { action ->
                ActionButton(action, fill, if (tight) 14.dp else 20.dp, Modifier.graphicsLayer { alpha = dim }) { focused -> if (focused) focusedAction = action.id else if (focusedAction == action.id) focusedAction = null }
            }
        }
    }
}

/**
 * The primary slot's indeterminate bar, 6 dp above the button's bottom and 16 dp in from its sides (drawn from the
 * label's box, which sits centred in the 48 dp button inside its 20 dp padding).
 */
private fun Modifier.progressBar(color: Color, sweep: State<Float>, square: Boolean) = drawBehind {
    val left = -4.dp.toPx()
    drawProgress(color, left, size.height / 2 + FocusTargetHeight.toPx() / 2 - 6.dp.toPx() - 3.dp.toPx(), size.width - 2 * left, sweep.value, square)
}

/**
 * An indeterminate bar, 3 dp tall: the track at 20% of [color], and a segment 30% of its width at [at] (0 to 1) of its
 * crossing, which takes 1.2 s. It starts from the middle of the track, so the first frame already shows it moving; it
 * wraps unseen, past the right end. Its ends are round unless [square]. With a [fraction] the bar is filled from the left up to it instead.
 */
internal fun DrawScope.drawProgress(color: Color, left: Float, top: Float, width: Float, at: Float, square: Boolean, fraction: Float? = null) {
    val h = 3.dp.toPx()
    val corner = CornerRadius(if (square) 0f else h / 2)
    drawRoundRect(color, Offset(left, top), Size(width, h), corner, alpha = 0.2f)
    if (fraction != null) {
        if (fraction > 0f) drawRoundRect(color, Offset(left, top), Size(maxOf(width * fraction.coerceAtMost(1f), h), h), corner)
        return
    }
    val x = (at + 0.5f) % 1f
    val segment = width * 0.3f
    clipRect(left, top, left + width, top + h) {
        drawRoundRect(color, Offset(left - segment + x * (width + segment), top), Size(segment, h), corner)
    }
}

@Composable
private fun ActionButton(action: Action, resting: Color, side: Dp, modifier: Modifier = Modifier, onFocusChanged: (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val folded = action.iconOnly || action.description != null && !focused
    OrbisButton(
        onClick = action.onClick,
        modifier = modifier
            .then(if (action.requester != null) Modifier.focusRequester(action.requester) else Modifier)
            .onFocusChanged { focused = it.isFocused; onFocusChanged(it.isFocused) }
            .then(if (action.description != null) Modifier.semantics { contentDescription = action.description } else Modifier),
        resting = resting,
        side = side,
    ) {
        if (action.icon != null) Icon(OrbisIcons.themed(action.icon), contentDescription = null, Modifier.size(20.dp))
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
    previews: PreviewStore?,
    onTileFocus: (String?, Boolean) -> Unit,
    onRowLeft: () -> Unit,
    onOpen: (Console) -> Unit,
    onLongPress: (Console) -> Unit,
    onOpenForm: (FocusRequester) -> Unit,
    onSearch: () -> Unit,
    onReceiveFromPc: (() -> Unit)?,
    receiveOpener: FocusRequester,
) {
    val list = focus.row
    val density = LocalDensity.current
    val keyline = remember(density, edge) { with(density) { KeylineBringIntoView(edge.toPx(), edge.toPx()) { list.canScrollBackward } } }
    val atlas = tileAtlas()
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
                val picture = tileImage(console, state, previews)
                SideEffect { focus.tileArt[console.id] = picture }
                // Out of the row's composition, its bounds are stale: a launch then grows from the centred card instead.
                DisposableEffect(console.id) { onDispose { focus.tileRects.remove(console.id); focus.tileArt.remove(console.id) } }
                ConsoleTile(
                    console = console,
                    isRegistered = state.isRegistered(console.id),
                    unlock = state.unlocks[console.id],
                    atlas = atlas,
                    scrim = scrim,
                    picture = picture,
                    words = wordsAlpha,
                    onClick = { onOpen(console) },
                    onLongClick = { onLongPress(console) },
                    modifier = Modifier
                        .size(tileWidth, tileHeight)
                        .onGloballyPositioned { focus.tileRects[console.id] = Rect(it.positionInRoot(), it.size.toSize()) }
                        .focusRequester(focus.tile(console.id))
                        .onFocusChanged {
                            if (it.isFocused) focus.lastTile = focus.tile(console.id)
                            onTileFocus(console.id, it.isFocused)
                        },
                )
            }
            item(key = "add") {
                UtilityTile(
                    state.consoles.size,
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
                    state.consoles.size,
                    if (state.searchTold && !state.isSearching && state.searchError != null) OrbisIcons.Alert else OrbisIcons.Refresh,
                    searchTold(state) ?: stringResource(R.string.consoles_search_again),
                    words = wordsAlpha,
                    onClick = onSearch,
                    modifier = Modifier.size(tileWidth, tileHeight).focusRequester(focus.searchTile).onFocusChanged {
                        if (it.isFocused) focus.lastTile = focus.searchTile
                        onTileFocus(null, it.isFocused)
                    },
                )
            }
            if (onReceiveFromPc != null) item(key = "receive") {
                UtilityTile(
                    state.consoles.size,
                    OrbisIcons.Laptop,
                    stringResource(R.string.receive_from_pc),
                    words = wordsAlpha,
                    onClick = onReceiveFromPc,
                    modifier = Modifier.size(tileWidth, tileHeight).focusRequester(focus.receiveTile).focusRequester(receiveOpener).onFocusChanged {
                        if (it.isFocused) focus.lastTile = focus.receiveTile
                        onTileFocus(null, it.isFocused)
                    },
                )
            }
        }
    }
}

/**
 * A console: a frame of the Orbit world (one per console, from the palette's atlas, cropped its own way), graded by
 * state, under a bottom scrim with the name in the display face, the state and the address; the kind in the top right
 * corner and, when the probe found one, the enabler in the top left. Read out as "name, kind, state, address".
 */
@Composable
private fun ConsoleTile(
    console: Console,
    isRegistered: Boolean,
    unlock: Unlock?,
    atlas: ImageBitmap,
    scrim: ImageBitmap,
    picture: ImageBitmap?,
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
        console.address,
    )
    val small = MaterialTheme.typography.labelSmall
    // Where not all of it fits, a theme keeps the kind and the state whole: the address, in its wider type, is the hero's too. The own look stays as it was.
    val tight = largest() && !colors.own
    OrbisCard(onClick = onClick, onLongClick = onLongClick, modifier = modifier.semantics { contentDescription = description }) {
        Box(Modifier.fillMaxSize().tileArt(atlas, scrim, picture, console.id, console.state, colors))
        Row(Modifier.fillMaxWidth().padding(if (tight) 5.dp else 8.dp).graphicsLayer { alpha = words() }, verticalAlignment = Alignment.CenterVertically) {
            val enabler = @Composable {
                if (unlock is Unlock.Hen) CornerPill {
                    Icon(OrbisIcons.LockOpen, contentDescription = null, Modifier.size(14.dp), tint = colors.hen.takeOrElse { LocalContentColor.current })
                    Spacer(Modifier.width(6.dp))
                    Text(unlock.name, style = small, maxLines = 1, overflow = if (tight) TextOverflow.Ellipsis else TextOverflow.Clip)
                }
            }
            if (tight) Box(Modifier.weight(1f)) { enabler() } else { enabler(); Spacer(Modifier.weight(1f)) }
            CornerPill { Text(console.kind, style = small, color = colors.textMuted, maxLines = 1) }
        }
        Column(Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = words() }.padding(12.dp).clearAndSetSemantics { this[OverArt] = true }) {
            Text(
                console.name,
                style = MaterialTheme.typography.titleMedium.display().copy(fontSize = 20.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!colors.own) MetaLine(gap = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(console.state.dotColor(colors), DotShape))
                    Spacer(Modifier.width(6.dp))
                    Text(state, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(console.address, Modifier.layoutId(KIND), style = MaterialTheme.typography.bodySmall.figures().copied(), color = colors.textMuted, maxLines = 1)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(console.state.dotColor(colors), DotShape))
                Spacer(Modifier.width(6.dp))
                Text(state, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(12.dp))
                Text(console.address, style = MaterialTheme.typography.bodySmall.figures().copied(), color = colors.textMuted, maxLines = 1)
            }
        }
    }
}

/**
 * A 24 dp pill in a tile's top corner, over the art's own brightest pixels: black at 80%, so its 14 sp text keeps 7:1
 * even over white (60% would give 5.7:1). ContrastTest checks it over white ([Underlay]); TalkBack has it in the tile's
 * description already.
 */
@Composable
private fun CornerPill(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .semantics { hideFromAccessibility(); this[Underlay] = listOf(Color.White, PillFill) }
            .heightIn(min = 24.dp)
            .background(PillFill, PillShape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private val PillFill = Color.Black.copy(alpha = 0.8f)

/**
 * A plain glass tile with a 32 dp pictogram and a label: the row's own actions. Two lines, never cut. The [consoles] come
 * before it: more of them push it along, and the one with the focus comes back into view.
 */
@Composable
private fun UtilityTile(consoles: Int, icon: ImageVector, label: String, words: () -> Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val view = remember { BringIntoViewRequester() }
    val focused = remember { booleanArrayOf(false) }
    LaunchedEffect(consoles) { if (focused[0]) view.bringIntoView() }
    OrbisCard(onClick = onClick, modifier = modifier.onFocusChanged { focused[0] = it.isFocused }.bringIntoViewRequester(view), color = OrbisTheme.colors.glass) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 3.dp), // two lines fit at the Large size with 1.3 text
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(OrbisIcons.themed(icon), contentDescription = null, Modifier.size(32.dp).semantics { this[TileIcon] = icon })
            Text(label, Modifier.graphicsLayer { alpha = words() }, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

/** How much black and how much amber go over the art for a console in [state]. */
private fun grade(state: ConsoleState?): Pair<Float, Float> = when (state) {
    ConsoleState.Standby -> 0.25f to 0.06f
    ConsoleState.Unknown -> 0.6f to 0f
    else -> 0f to 0f
}

/**
 * The console's [picture] (its game's icon or last screen) centre-cropped, else one frame of the 4×2 atlas per console,
 * cropped its own way (zoom 1, 1.6 or 2.2, from 30% or 70% across), so no two tiles look alike; graded by state (standby
 * darker and a little of its dot's amber, unknown mostly black), then the bottom scrim.
 */
internal fun Modifier.tileArt(atlas: ImageBitmap, scrim: ImageBitmap, picture: ImageBitmap?, id: String, state: ConsoleState, colors: OrbisColors, tint: ColorFilter? = coverTint(colors.cover)) = drawBehind {
    val w = size.width.roundToInt()
    val h = size.height.roundToInt()
    if (picture != null) {
        // The largest part of the picture with the tile's shape, from its centre.
        val sw = minOf(picture.width, picture.height * w / h)
        val sh = minOf(picture.height, picture.width * h / w)
        drawImage(picture, IntOffset((picture.width - sw) / 2, (picture.height - sh) / 2), IntSize(sw, sh), dstSize = IntSize(w, h))
    } else drawAtlasFrame(atlas, id, w, h, tint)
    val (dim, warm) = grade(state)
    if (dim > 0f) drawRect(Color.Black, alpha = dim)
    if (warm > 0f) drawRect(state.dotColor(colors), alpha = warm)
    val top = (h * 0.3f).roundToInt()
    drawImage(scrim, IntOffset.Zero, IntSize(scrim.width, scrim.height), IntOffset(0, top), IntSize(w, h - top))
}

/** The Orbit palette's 4×2 atlas of frames the console tiles are cut from. */
@Composable
internal fun tileAtlas() = ImageBitmap.imageResource(
    if (OrbisTheme.appearance.orbit == OrbitPalette.Indigo) R.drawable.orbit_indigo_tiles else R.drawable.orbit_graphite_tiles,
)

private fun DrawScope.drawAtlasFrame(atlas: ImageBitmap, id: String, w: Int, h: Int, tint: ColorFilter?) {
    val hash = id.lowercase().hashCode()
    val frame = Math.floorMod(hash, 8)
    val zoom = TileZooms[Math.floorMod(hash / 8, TileZooms.size)]
    val across = if (Math.floorMod(hash / 24, 2) == 0) 0.3f else 0.7f
    val fw = atlas.width / 4
    val fh = atlas.height / 2
    val sw = (fw / zoom).roundToInt()
    val sh = (fh / zoom).roundToInt()
    drawImage(atlas, IntOffset(frame % 4 * fw + ((fw - sw) * across).roundToInt(), frame / 4 * fh + (fh - sh) / 2), IntSize(sw, sh), dstSize = IntSize(w, h), colorFilter = tint)
}

/** Over a last screen, under the grade and the scrims: the hero's text keeps its contrast over any game's picture. */
private const val SnapshotVeil = 0.55f

/** Taller by [px] at the top, drawn from there: the backdrop runs under the top bar, past the overscan margin. */
private fun Modifier.growUp(px: Float) = layout { measurable, constraints ->
    val top = px.roundToInt()
    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + top))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -top) }
}

/** A stored picture, decoded off the main thread; null while it decodes, or when there is none. [version] reads it again. */
@Composable
private fun rememberPreview(file: File?, version: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, file, version) {
        value = file?.let { f -> withContext(Dispatchers.IO) { runCatching { if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null }.getOrNull() } }
    }
    return picture
}

/** The running game's icon: only from a console known to be unlocked, which is where it came from. */
@Composable
private fun gameIcon(console: Console, state: ConsolesUiState, previews: PreviewStore?): ImageBitmap? =
    rememberPreview(previews?.icon(console.runningTitleId)?.takeIf { state.unlocks[console.id] is Unlock.Hen }, state.previews)

/** What the tile shows ([tilePicture]): the game's icon, its last screen, or null for the art. */
@Composable
private fun tileImage(console: Console, state: ConsolesUiState, previews: PreviewStore?): ImageBitmap? {
    val icon = gameIcon(console, state, previews)
    val shot = rememberPreview(previews?.snapshot(console.id), state.previews)
    return when (tilePicture(hasIcon = icon != null, hasLastScreen = shot != null)) {
        TilePicture.GameIcon -> icon
        TilePicture.LastScreen -> shot
        TilePicture.Art -> null
    }
}

/** Under the hero's name: the game the console is running, with its icon in a small square when there is one. */
@Composable
private fun RunningGame(console: Console, icon: ImageBitmap?) {
    val name = console.runningAppName?.takeIf { it.isNotBlank() } ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Image(icon, contentDescription = null, Modifier.size(40.dp).clip(MaterialTheme.shapes.extraSmall), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(12.dp))
        }
        Text(name, style = MaterialTheme.typography.bodyLarge, color = OrbisTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val TileZooms = listOf(1f, 1.6f, 2.2f)

internal fun ConsoleState.dotColor(c: OrbisColors) = when (this) {
    ConsoleState.Ready -> c.ok
    ConsoleState.Standby -> c.info.takeOrElse { c.warn }
    ConsoleState.Unknown -> c.textMuted
}

/**
 * ⋯ More: a sheet from the right over the dimmed billboard, the focus kept inside. Details first, in a table
 * (kind, address, registration, the PSN account it was made with, the unlock), then Stream settings (registered)
 * and "Forget on this TV" in red text; at the foot Wake (in standby) or Register, and Close. The focus opens on the
 * first harmless action, never on Forget; Forget asks first, naming the console, with Cancel focused. Stream settings, with
 * its values under it, opens a second level in the same sheet ([streamLevel]): the app-wide resolution, frame rate,
 * bitrate and codec, each stepped and kept by Left, Right or OK, then Done.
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
    onClose: () -> Unit = {},
    streamLevel: Boolean = false,
    /** As stored, every console's: stepped and saved as they are, never as this console resolves them. */
    settings: StreamSettings = StreamSettings(),
    hevcAllowed: Boolean = false,
    onOpenStream: () -> Unit = {},
    onCloseStream: () -> Unit = {},
    onSettingsChange: (StreamSettings) -> Unit = {},
    /** What other devices do on this console; null: not offered. */
    onOpenOthers: (() -> Unit)? = null,
) {
    val type = MaterialTheme.typography
    val registered = state.isRegistered(console.id)
    val confirming = state.selected?.confirmingForget == true
    val title = type.displaySmall // Archivo, 32 sp
    // A console that wakes or is registered meanwhile drops Wake or Register: the focus goes to the first action.
    SideSheet(Modifier.keepFocusIn(listOf(registered, console.state == ConsoleState.Ready), focus.sheet)) {
        if (streamLevel) {
            StreamSettingsLevel(console, settings, hevcAllowed, focus.streamFirst, onSettingsChange)
            listOf(SheetAction(stringResource(R.string.controllers_done), onClick = onCloseStream))
        } else if (confirming) {
            sheetConfirm(
                stringResource(R.string.forget_question, state.label(console)),
                stringResource(R.string.console_forget_explain),
                stringResource(R.string.console_forget),
                focus.sheetCancel,
                onCancelForget,
                onForget,
            )
        } else {
            Text(console.name, Modifier.semantics { heading() }, style = title)
            Column {
                DetailLine(R.string.sheet_kind, console.kind)
                DetailLine(R.string.sheet_address, console.address, mono = true)
                DetailLine(R.string.sheet_registration, stringResource(if (registered) R.string.sheet_registered else R.string.console_unregistered))
                if (registered) state.accountOf(console.id)?.let { account ->
                    val saved = state.savedAccounts.firstOrNull { it.accountId == account } ?: PsnAccount(account, null)
                    DetailLine(R.string.sheet_account, accountLabel(saved))
                }
                when (val unlock = state.unlocks[console.id]) {
                    is Unlock.Hen -> DetailLine(
                        R.string.sheet_unlock,
                        when {
                            unlock.folderOnly -> stringResource(R.string.unlock_by_folder, unlock.name)
                            unlock.name == UnlockDetect.OTHER -> stringResource(R.string.unlock_unknown)
                            else -> listOfNotNull(unlock.name, unlock.version).joinToString(" ")
                        },
                    )
                    Unlock.RemotePlayOnly -> DetailLine(R.string.sheet_unlock, stringResource(R.string.unlock_remote_play_only))
                    null -> Unit
                }
            }
            // The first focus is always harmless: Register or Wake when offered, else Stream settings (it only opens a
            // level), else Close.
            val first = when {
                !registered -> SheetAction(stringResource(R.string.hero_register), focus.sheet, main = true, onClick = onRegister)
                // Also one not known to sleep: its primary slot is Play.
                console.state != ConsoleState.Ready -> SheetAction(stringResource(R.string.console_wake), focus.sheet, main = true, onClick = onWake)
                else -> null
            }
            if (registered) {
                OrbisButton(
                    onClick = onOpenStream,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus.sheetStream).then(if (first != null) Modifier else Modifier.focusRequester(focus.sheet)),
                    row = true,
                ) {
                    // A choice's value under its name (64 dp): what is set, without opening it. Smaller, not dimmer:
                    // 72% on the resting row's glass is 5:1, under the 7:1 its 15 sp needs.
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text(stringResource(R.string.session_settings))
                        Text(
                            settingsSummary(settings),
                            style = if (OrbisTheme.colors.own) type.bodySmall.figures() else type.bodySmall, // units, nothing to copy: in a theme's wider figures it is cut
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(OrbisIcons.Chevron, contentDescription = null, Modifier.size(20.dp))
                }
            }
            onOpenOthers?.let { SheetButton(stringResource(R.string.others_open), it, Modifier.focusRequester(focus.sheetOthers)) }
            if (registered) {
                SheetButton(stringResource(R.string.console_forget), onAskForget, Modifier.focusRequester(focus.sheetForget), look = SheetLook.DangerLine)
            }
            listOfNotNull(first, SheetAction(stringResource(R.string.sheet_close), onClick = onClose))
        }
    }
}

/**
 * The console's side sheet, shared with the Store's: the screen dimmed under it, an opaque raised panel at the right
 * edge, the top bar covered, the focus kept inside, its content in one scrolling column 12 dp apart. Up and Down
 * past its last control scroll it: the text there takes no focus. A line of the text that Up would scroll out of view
 * gives the focus to the foot, and the text goes back to its start. [modifier] goes where the console's sheet keeps its
 * focus in. With a yes to give ([SheetAction.changes]) Tactical's caution band is over it. [content] gives back the actions of the bar at the foot ([SheetFoot]), which stay on screen under a content
 * taller than the window: that one opens at its top and fades where it goes on.
 */
@Composable
internal fun SideSheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> List<SheetAction>) {
    val overscan = overscanPadding()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val foot = remember { FocusRequester() }
    val ring = if (OrbisTheme.appearance.theme == Theme.Premiere) 0.dp else SheetSide // the text's fade goes over a theme's ring too
    val focused = remember { FocusedTop() }
    val bar = LocalTopBar.current
    DisposableEffect(bar) {
        bar.covered = true
        onDispose { bar.covered = false }
    }
    Box(
        Modifier
            .fillMaxSize()
            .fillWindow(LocalWindowInfo.current.containerSize)
            .semantics { this[Underlay] = listOf(SheetDim) }
            .background(SheetDim),
    ) {
        var actions = emptyList<SheetAction>()
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(SheetWidth)
                .raisedPanel(RoundedCornerShape(topStart = corner(20.dp), bottomStart = corner(20.dp)))
                .then(modifier)
                .onKeyEvent {
                    // The key ends here: gone on, it brings the focused control, so the text's end, back on a TV.
                    val down = it.key == Key.DirectionDown
                    if (scroll.maxValue == 0 || it.type != KeyEventType.KeyDown || !(down || it.key == Key.DirectionUp)) return@onKeyEvent false
                    if (!focus.moveFocus(if (down) FocusDirection.Down else FocusDirection.Up)) {
                        val by = 0.75f * scroll.viewportSize
                        // Above the foot it is a line of the text's: out of view, it would still take an OK.
                        val leaves = !down && focused.bounds()?.let { it.top < scroll.viewportSize && it.bottom + minOf(by, scroll.value.toFloat()) > scroll.viewportSize } == true
                        if (leaves) foot.requestFocus()
                        scope.launch { if (leaves) scroll.animateScrollTo(0) else scroll.animateScrollBy(if (down) by else -by) }
                    }
                    true
                }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroupReading(focused),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = SheetSide - ring)
                    .fadeCutText(scroll, OrbisTheme.colors.panel)
                    .verticalScroll(scroll)
                    .padding(start = ring, end = ring, top = overscan.calculateTopPadding() + 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { actions = content() }
            SheetFoot(actions, SheetWidth, foot)
        }
        if (actions.any { it.changes }) Spacer(Modifier.align(Alignment.TopEnd).size(SheetWidth, CautionHeight).cautioned())
    }
}

/**
 * One of the actions at a side sheet's foot; [danger] is one that cannot be undone, [changes] the yes to a question, [name]
 * what in its label is a name, never in capitals, [main] the one it is open for. [up] is a line at the end of the text,
 * for Up: with more text than fits it is below the foot, where Up would not look for it. Not [enabled], its label says why, and it is there to be read.
 */
internal data class SheetAction(val label: String, val focus: FocusRequester? = null, val danger: Boolean = false, val changes: Boolean = danger, val main: Boolean = changes, val name: String = "", val up: FocusRequester? = null, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * The dark bar at the foot of a side sheet [width] wide: its actions side by side, one size for all and 12 dp apart; one
 * alone takes the whole row. The labels share the largest size at which each fits in two lines with no word cut. [first]
 * is the first one's.
 */
@Composable
internal fun SheetFoot(actions: List<SheetAction>, width: Dp, first: FocusRequester = remember { FocusRequester() }) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val labels = actions.map { it.label }
    val foot = OrbisTheme.colors.foot
    val size = remember(labels, width, style, density) {
        val room = with(density) { ((width - SheetSide * 2 - SheetGap * (labels.size - 1)) / labels.size.coerceAtLeast(1) - SheetButtonPadding * 2).roundToPx() }
        val tall = with(density) { (SheetButtonHeight - 12.dp).roundToPx() }
        SheetLabelSizes.firstOrNull { size ->
            labels.all { label ->
                val two = measurer.measure(label, sheetLabel(style, size), constraints = Constraints(maxWidth = room))
                two.lineCount <= 2 && two.size.height <= tall && label.split(' ').all { measurer.measure(it, sheetLabel(style, size), softWrap = false).size.width <= room }
            }
        } ?: SheetLabelSizes.last
    }
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { this[Underlay] = listOf(foot) }
            .background(foot, RoundedCornerShape(bottomStart = corner(20.dp)))
            .padding(horizontal = SheetSide, vertical = maxOf(36.dp, overscanPadding().calculateBottomPadding())),
        horizontalArrangement = Arrangement.spacedBy(SheetGap),
    ) {
        actions.forEachIndexed { i, it ->
            // By its label: Wake gone, Close is not Wake's button with another word, focus and all.
            key(it.label) {
                SheetButton(
                    it.label, it.onClick,
                    Modifier.weight(1f).focusProperties { if (it.up != null) up = it.up }.then(if (it.focus == null) Modifier else Modifier.focusRequester(it.focus)).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                    if (it.danger && it.main) SheetLook.Danger else if (it.danger) SheetLook.DangerAsked else if (it.main) SheetLook.Main else SheetLook.Plain, size, it.name, it.enabled,
                )
            }
        }
    }
}

/** [Plain], [Main] (the yes to a question, or what the sheet is open for), [Danger] and [DangerAsked] (what is asked about first) stand at the foot; the lines, in the content, are for what is asked for less often. */
internal enum class SheetLook { Plain, Main, Danger, DangerAsked, Line, DangerLine }

/**
 * A side sheet's button: one box whether focused or not. At rest a grey fill (a dangerous one an outline and red text, a
 * line only its text under a hairline); focused, a white fill inside a white ring. A theme draws it as its other buttons.
 */
@Composable
internal fun SheetButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, look: SheetLook = SheetLook.Line, size: Int = SheetLabelSizes.first, name: String = "", enabled: Boolean = true) {
    val c = OrbisTheme.colors
    val focused = rememberFocused()
    val on = focused.value
    val line = look == SheetLook.Line || look == SheetLook.DangerLine
    val danger = look == SheetLook.Danger || look == SheetLook.DangerAsked || look == SheetLook.DangerLine
    val resting = when (if (enabled) look else SheetLook.Plain) {
        SheetLook.Plain -> c.glass
        SheetLook.Main -> c.main.takeOrElse { c.glass }
        SheetLook.Danger -> c.delete.takeOrElse { Color.Transparent }
        else -> Color.Transparent
    }
    val words = if (!enabled) c.textMuted else if (look == SheetLook.Main) c.onMain else if (look == SheetLook.Danger) c.onDelete else if (danger) c.danger else c.control
    val ink = if (on) c.onFocus.takeOrElse { words } else words
    val corner = corner(12.dp)
    val edge = if (!enabled) c.divider else if (look == SheetLook.Plain) c.outline else if (look == SheetLook.DangerAsked && !c.own) c.dangerEdge else Color.Transparent
    Surface(
        onClick = { if (enabled) onClick() },
        modifier = modifier.semantics { role = Role.Button; if (!enabled) disabled() }.focusLook(focused, 1f, resting = resting).outlined({ on }, MaterialTheme.shapes.small, edge),
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        // Drawn here, from [focused], as the app's other controls are (see rememberFocused).
        colors = ClickableSurfaceDefaults.colors(Color.Transparent, ink, Color.Transparent, ink, Color.Transparent, ink),
        scale = ClickableSurfaceDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (line) FocusTargetHeight else SheetButtonHeight)
                .drawBehind {
                    fun box(color: Color, inset: Dp, stroke: Dp? = null) {
                        val by = inset.toPx() + (stroke?.toPx() ?: 0f) / 2
                        drawRoundRect(color, Offset(by, by), Size(this.size.width - 2 * by, this.size.height - 2 * by), CornerRadius((corner.toPx() - by).coerceAtLeast(0f)), stroke?.let { Stroke(it.toPx()) } ?: Fill)
                    }
                    when {
                        on && c.own -> { box(c.ring, 0.dp, 2.dp); box(c.focus, 5.dp) }
                        line -> drawRect(c.divider, size = Size(this.size.width, 1.dp.toPx()))
                        danger && c.own -> box(c.glass, 0.dp, 2.dp)
                        else -> box(resting, 0.dp)
                    }
                }
                .padding(horizontal = SheetButtonPadding, vertical = if (line) 8.dp else 0.dp), // two lines stay inside the fill; the foot's fit as they are
            contentAlignment = Alignment.Center,
        ) { Text(MaterialTheme.typography.labelLarge.run { addressed(naming(label, name)) }, style = sheetLabel(MaterialTheme.typography.labelLarge, size), maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

private fun sheetLabel(style: TextStyle, size: Int) = style.copy(fontSize = size.sp, lineHeight = 1.2.em, textAlign = TextAlign.Center)

private val SheetLabelSizes = 18 downTo 12
private val SheetSide = 48.dp
private val SheetGap = 12.dp
private val SheetButtonHeight = 56.dp
private val SheetButtonPadding = 12.dp

/**
 * Fades text into [color], at an edge it goes on past: there is more that way. No deeper than what is hidden there. Null: over
 * whatever is behind it, in a layer that cuts what is drawn past its sides (the glow of the Store's progress).
 */
internal fun Modifier.fadeCutText(scroll: ScrollState, color: Color?) = (if (color == null) graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen) else semantics { this[Underlay] = listOf(color) }).drawWithContent {
    drawContent()
    val edge = color ?: Color.Transparent
    val inside = color?.copy(alpha = 0f) ?: Color.Black
    val blend = if (color == null) BlendMode.DstIn else BlendMode.SrcOver
    val above = minOf(48.dp.toPx(), scroll.value.toFloat())
    val below = minOf(48.dp.toPx(), (scroll.maxValue - scroll.value).toFloat())
    if (above > 0) drawRect(Brush.verticalGradient(listOf(edge, inside), endY = above), size = Size(size.width, above), blendMode = blend)
    if (below > 0) drawRect(Brush.verticalGradient(listOf(inside, edge), startY = size.height - below, endY = size.height), Offset(0f, size.height - below), Size(size.width, below), blendMode = blend)
}

/** A question's [text] over its [buttons]. Taller than the screen, Up and Down scroll the text and the buttons keep their place and the focus. */
@Composable
internal fun TextOverButtons(modifier: Modifier, gap: Dp, text: @Composable ColumnScope.() -> Unit, buttons: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column(
        modifier.onKeyEvent {
            val down = it.key == Key.DirectionDown
            if (scroll.maxValue == 0 || it.type != KeyEventType.KeyDown || !(down || it.key == Key.DirectionUp)) return@onKeyEvent false
            scope.launch { scroll.animateScrollBy((if (down) 0.75f else -0.75f) * scroll.viewportSize) }
            true
        },
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Column(Modifier.weight(1f, fill = false).fadeCutText(scroll, color = null).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(gap), content = text)
        buttons()
    }
}

/**
 * A side sheet's confirmation (the console's Forget, the Store's Install and Remove): the [question] as its title, what
 * will happen under it ([explain], unless blank), and for the foot the safe answer ([cancel]), focused through [cancelFocus], and the action, red
 * text when [danger].
 */
@Composable
internal fun sheetConfirm(
    question: String,
    explain: String,
    action: String,
    cancelFocus: FocusRequester,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    danger: Boolean = true,
    cancel: String = stringResource(R.string.consoles_add_cancel),
): List<SheetAction> {
    Text(question, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
    if (explain.isNotBlank()) Text(MaterialTheme.typography.bodyMedium.addressed(explain), style = MaterialTheme.typography.bodyMedium, color = OrbisTheme.colors.textMuted)
    return listOf(SheetAction(cancel, cancelFocus, onClick = onCancel), SheetAction(action, danger = danger, changes = true, onClick = onConfirm))
}

/**
 * The sheet's second level: the stream settings for every console on this TV, one full-width row each, its value
 * between chevrons (Left steps down, Right and OK up; one width whatever the value); under Codec, why this console
 * streams H.264 when it cannot use HEVC; Done is at the foot. TalkBack hears the scope as the pane's title and each value
 * as its row's state.
 */
@Composable
private fun StreamSettingsLevel(console: Console, settings: StreamSettings, hevcAllowed: Boolean, first: FocusRequester, onChange: (StreamSettings) -> Unit) {
    val type = MaterialTheme.typography
    val muted = OrbisTheme.colors.textMuted
    val title = stringResource(R.string.session_settings)
    val scope = stringResource(R.string.stream_settings_scope)
    Column(Modifier.semantics { paneTitle = "$title. $scope" }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.semantics { heading() }, style = type.displaySmall)
        Text(scope, style = type.bodyMedium, color = muted)
        SettingRow(stringResource(R.string.setting_resolution), settings.resolution.label(), Modifier.focusRequester(first)) { onChange(SettingSteps.resolution(settings, it)) }
        SettingRow(stringResource(R.string.setting_fps), stringResource(R.string.setting_fps_value, settings.fps)) { onChange(SettingSteps.fps(settings)) }
        SettingRow(
            stringResource(R.string.setting_bitrate),
            settings.bitrateKbps?.let { stringResource(R.string.setting_bitrate_mbps, it / 1000) }
                ?: stringResource(R.string.setting_bitrate_auto, settings.effectiveBitrateKbps / 1000),
        ) { onChange(SettingSteps.bitrate(settings, it)) }
        // The stored codec; a console that cannot use HEVC streams H.264 and says why, 4 dp under it.
        val codec = settings.codec.label()
        val why = when {
            hevcAllowed -> null
            !console.isPs5 -> stringResource(R.string.setting_codec_ps4)
            else -> stringResource(R.string.setting_codec_no_decoder)
        }
        val spoken = if (settings.codec == VideoCodec.H265 && why != null) stringResource(R.string.setting_codec_fallback, codec) else codec
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SettingRow(stringResource(R.string.setting_codec), codec, spoken = listOfNotNull(spoken, why).joinToString(". ")) {
                onChange(SettingSteps.codec(settings, hevcAllowed))
            }
            why?.let { Text(it, style = type.bodySmall, color = muted) }
        }
    }
}

/** A setting: its name, then its value between ‹ › in tabular figures; Left steps it down ([onStep] -1), Right and OK up. */
@Composable
private fun SettingRow(label: String, value: String, modifier: Modifier = Modifier, spoken: String = value, onStep: (Int) -> Unit) {
    OrbisButton(
        onClick = { onStep(1) },
        modifier = modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) onStep(by)
                true
            }
            .semantics {
                contentDescription = label
                stateDescription = spoken
            },
        row = true,
    ) {
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        val chevron = LocalContentColor.current.copy(alpha = 0.72f)
        Icon(OrbisIcons.Chevron, contentDescription = null, Modifier.size(20.dp).graphicsLayer { scaleX = -1f }, tint = chevron)
        Text(value, style = LocalTextStyle.current.figures(), maxLines = 1)
        Icon(OrbisIcons.Chevron, contentDescription = null, Modifier.size(20.dp), tint = chevron)
    }
}

/** The level's values on one line, for the row that opens it: "720p · 60 fps · Auto · H.264". */
@Composable
private fun settingsSummary(settings: StreamSettings) = listOf(
    settings.resolution.label(),
    stringResource(R.string.setting_fps_value, settings.fps),
    settings.bitrateKbps?.let { stringResource(R.string.setting_bitrate_mbps, it / 1000) } ?: stringResource(R.string.setting_bitrate_auto_short),
    settings.codec.label(),
).joinToString(" · ")

private fun VideoCodec.label() = if (this == VideoCodec.H265) "HEVC" else "H.264"

private fun Resolution.label() = "${height}p"

/** A detail of the sheet: its label (15 sp, 72%) over its value (18 sp, white). */
@Composable
internal fun DetailRow(label: Int, value: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    val type = MaterialTheme.typography
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(label), style = type.bodySmall, color = OrbisTheme.colors.textMuted)
        Text(value, style = type.titleSmall.copy(fontWeight = FontWeight.Normal).let { if (mono) it.mono() else it })
    }
}

/** A detail as a table's line: its label at the left, its value at the right, a hairline over them. */
@Composable
internal fun DetailLine(label: Int, value: String, mono: Boolean = false) = DetailLine(stringResource(label), value, mono = mono)

@Composable
internal fun DetailLine(label: String, value: String, style: TextStyle = MaterialTheme.typography.bodySmall, mono: Boolean = false) {
    val type = MaterialTheme.typography
    val line = OrbisTheme.colors.divider
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .drawBehind { drawRect(line, size = Size(size.width, 1.dp.toPx())) }
            .heightIn(min = 36.dp)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = style, color = OrbisTheme.colors.textMuted)
        val said = type.titleSmall.copy(fontWeight = FontWeight.Normal, textAlign = TextAlign.End).let { if (mono) it.mono() else it }
        Text(said.addressed(value), Modifier.weight(1f), style = said)
    }
}

// 432: a value between chevrons, "Débito ‹ Automático (10 Mbit/s) ›", fits a row on one line.
private val SheetWidth = 432.dp
private val TileGap = 16.dp

/**
 * A raised panel over the backdrop (the sheet, the registration steps): opaque #1C1C20, as the spec asks where there is
 * no scrim under it. Glass would let the bright rods through, and a resting button (glass on glass) and the red
 * Forget would fall under 7:1 there.
 */
@Composable
internal fun Modifier.raisedPanel(shape: Shape): Modifier {
    val c = OrbisTheme.colors
    return semantics { this[Underlay] = listOf(c.panel) }.panel(c, shape)
}

internal val SheetDim = Color.Black.copy(alpha = 0.6f)

/**
 * When a change of [key] takes the focused control out of this group (it had the focus, now nothing in it has), the focus
 * goes to [fallback]: left alone it is lost, and a TV's window gives it to the top bar.
 */
@Composable
internal fun Modifier.keepFocusIn(key: Any?, fallback: FocusRequester): Modifier {
    var focused by remember { mutableStateOf(false) }
    val hadFocus = focused // read while composing the change, before it removes anything
    LaunchedEffect(key) { if (hadFocus && !focused) fallback.requestFocus() }
    return onFocusChanged { focused = it.hasFocus }
}

/** Text over a tile's own art and scrim, not over the backdrop: ContrastTest leaves it to the screenshots. */
internal val OverArt = SemanticsPropertyKey<Boolean>("OverArt")


/**
 * Lays this out past its parent's margins: [side] wider on the left and the right, [bottom] taller below and [top]
 * above, so it reaches the screen's edges (the overscan margins the app shell keeps).
 */
internal fun Modifier.bleed(side: Dp, bottom: Dp, top: Dp = 0.dp) = layout { measurable, constraints ->
    val s = side.roundToPx()
    val b = bottom.roundToPx()
    val t = top.roundToPx()
    val width = constraints.maxWidth + 2 * s
    val height = constraints.maxHeight + b + t
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-s, -t) }
}

/** Lays this out over the whole [window], whatever margins it sits in: a page under the top bar has more than [bleed] undoes. */
internal fun Modifier.fillWindow(window: IntSize) = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints.fixed(window.width, window.height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-(coordinates?.positionInRoot() ?: Offset.Zero).round()) }
}

/** Scrolls a focused control only as far as needed to keep it [top] and [bottom] px clear of the edges. */
@OptIn(ExperimentalFoundationApi::class)
internal class MarginBringIntoView(private val top: Float, private val bottom: Float) : BringIntoViewSpec {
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
