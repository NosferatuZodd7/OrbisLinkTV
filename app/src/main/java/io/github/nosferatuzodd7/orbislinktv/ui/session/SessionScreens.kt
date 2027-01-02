// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.session

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ToneText
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.session.mayKeepFrame
import io.github.nosferatuzodd7.orbislinktv.session.copyFrame
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import kotlin.math.roundToInt
import androidx.compose.runtime.rememberUpdatedState
import io.github.nosferatuzodd7.orbislinktv.session.LastSessionStore
import io.github.nosferatuzodd7.orbislinktv.session.LastSession
import androidx.compose.runtime.setValue
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import io.github.nosferatuzodd7.orbislinktv.ui.showsPageTop
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.tv.material3.Icon
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.paneTitle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ButtonLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerFamily
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerManager
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionCoordinator
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionError
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.SessionState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.StreamStats
import io.github.nosferatuzodd7.orbislinktv.session.CapturePointer
import io.github.nosferatuzodd7.orbislinktv.session.PictureOffset
import io.github.nosferatuzodd7.orbislinktv.session.StreamInput
import io.github.nosferatuzodd7.orbislinktv.session.StreamSettingsStore
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.NumericKeypad
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.TextOverButtons
import io.github.nosferatuzodd7.orbislinktv.ui.settings.labelRes
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.asTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.cautioned
import io.github.nosferatuzodd7.orbislinktv.ui.theme.edged
import io.github.nosferatuzodd7.orbislinktv.ui.theme.figures
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import kotlin.math.sign

@StringRes
internal fun SessionError.labelRes() = when (this) {
    SessionError.NotRegistered -> R.string.session_error_not_registered
    SessionError.CredentialsUnavailable -> R.string.session_error_credentials
    SessionError.SessionRefused -> R.string.session_error_refused
    SessionError.RegistrationUnknown -> R.string.session_error_registration_unknown
    SessionError.RemotePlayOff -> R.string.session_error_remote_play_off
    SessionError.InUse -> R.string.error_console_in_use
    SessionError.ConsoleCrashed -> R.string.error_console_crashed
    SessionError.VersionMismatch -> R.string.error_version_mismatch
    SessionError.LoginPinRequired -> R.string.session_error_login_pin
    SessionError.Unreachable -> R.string.session_error_unreachable
    SessionError.ConnectTimeout -> R.string.session_error_timeout
    SessionError.ConnectionLost -> R.string.session_error_lost
    SessionError.DecoderUnavailable -> R.string.session_error_decoder
    SessionError.Internal -> R.string.error_remote_play_unavailable
}

/** Null for the user's own stop: it needs no explanation. */
@StringRes
internal fun EndReason.labelRes(): Int? = when (this) {
    EndReason.UserStopped -> null
    EndReason.ConsoleShutDown -> R.string.session_ended_console
    EndReason.AppBackgrounded -> R.string.session_ended_background
    EndReason.RestMode -> R.string.session_ended_rest
}

@StringRes
private fun ControllerFamily.labelRes() = when (this) {
    ControllerFamily.DualShock4 -> R.string.controller_family_ds4
    ControllerFamily.DualSense -> R.string.controller_family_dualsense
    ControllerFamily.DualSenseEdge -> R.string.controller_family_dualsense_edge
    ControllerFamily.Generic -> R.string.controller_family_generic
}

/**
 * The stream, full screen. Gamepads drive the console; Back (TV remote, or Options then Create on a controller) opens a
 * small menu with the stream's numbers, Resume and Disconnect. When the session ends, [onEnded] leaves the screen.
 */
@Composable
fun StreamRoute(coordinator: SessionCoordinator, controllers: ControllerManager, onEnded: () -> Unit) {
    val state by coordinator.state.collectAsState()
    val stats by coordinator.stats.collectAsState()
    val pads by controllers.controllers.collectAsState()
    val muted by coordinator.muted.collectAsState()
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val pictureStore = remember { StreamSettingsStore.create(context.applicationContext) }
    var picture by remember { mutableStateOf(pictureStore.loadPicture()) }
    var adjusting by remember { mutableStateOf(false) }
    var resizing by remember { mutableStateOf(false) }
    fun endAdjust() {
        adjusting = false
        pictureStore.savePicture(picture)
    }

    // Both are drawn over the passcode prompt, which needs the focus.
    val asked = state is SessionState.AwaitingLoginPin
    LaunchedEffect(asked) {
        if (!asked) return@LaunchedEffect
        menu = false
        if (adjusting) endAdjust()
    }

    // The menu's PS press, while it lasts, goes with whatever the pads hold.
    val psHeld = remember { booleanArrayOf(false) }
    val psPress = remember { arrayOfNulls<Job>(1) }
    fun send(pads: ControllerState) = coordinator.setControllerState(if (psHeld[0]) pads or ControllerState(buttons = ControllerState.PS) else pads)
    fun pressPs(ms: Long) {
        menu = false // the person sees what it opens
        psPress[0]?.cancel()
        psPress[0] = scope.launch {
            try {
                psHeld[0] = true
                send(controllers.state)
                delay(ms)
            } finally {
                psHeld[0] = false
                send(controllers.state)
            }
        }
    }

    // Only while the menu, the picture adjustment and the passcode prompt are closed does input go to the console; opening
    // one releases everything.
    val controls = menu || adjusting || asked
    DisposableEffect(controls) {
        if (controls) psPress[0]?.cancel()
        val input = if (controls) null else StreamInput(controllers, ::send) { menu = true }
        StreamInput.active = input
        onDispose {
            if (StreamInput.active === input) StreamInput.active = null
            input?.detach()
        }
    }
    CapturePointer() // the Sony touchpad gives finger positions, not a cursor, for the whole stream
    // Leaving the screen any other way ends the session: it never runs on unseen.
    DisposableEffect(Unit) { onDispose { if (!coordinator.state.value.isOver) coordinator.stop() } }
    // Once it has streamed, the stream is remembered for the Consoles screen when it ends (its last picture size).
    val lastSessions = remember { LastSessionStore.create(context.applicationContext) }
    val streamed = remember { arrayOfNulls<Pair<String, Long>>(1) }
    val lastStats = remember { arrayOfNulls<StreamStats>(2) }
    // None any more once the session is over, and when it was lost no frames in its last ones and only a part of a second's
    // in the one before them: the last but one with any is the picture it had.
    SideEffect { stats?.takeIf { (it.fps ?: 0.0) > 0 && it !== lastStats[0] }?.let { lastStats[1] = lastStats[0]; lastStats[0] = it } }
    LaunchedEffect(state) { (state as? SessionState.Streaming)?.let { if (streamed[0] == null) streamed[0] = it.console.id to System.currentTimeMillis() } }
    val saved = remember { booleanArrayOf(false) }
    fun saveSession() {
        val (id, start) = streamed[0]?.takeUnless { saved[0] } ?: return
        saved[0] = true
        val end = System.currentTimeMillis()
        val picture = lastStats[1] ?: lastStats[0]
        lastSessions.save(id, LastSession(end, end - start, picture?.height ?: 0, picture?.fps?.roundToInt() ?: 0))
    }
    // With the app away (the TV turned off) nothing is composed, and Android may close it: the end is seen and kept here, not
    // hours later, nor once it has closed.
    LaunchedEffect(Unit) {
        coordinator.state.first { it.isOver || it is SessionState.Stopping }
        saveSession()
    }
    DisposableEffect(Unit) { onDispose { saveSession() } }
    // The last screen played, for the Consoles screen: kept when the menu opens (before Disconnect) and when the session
    // ends; never protected content, never with the setting off, and nothing at all when the copy fails.
    val previews = remember { PreviewStore.create(context.applicationContext) }
    val surfaceView = remember { arrayOfNulls<SurfaceView>(1) }
    val keepScreens by rememberUpdatedState(OrbisTheme.appearance.saveLastScreen)
    val keptAt = remember { arrayOfNulls<Long>(1) }
    suspend fun keepLastScreen() {
        val id = streamed[0]?.first ?: return
        val view = surfaceView[0] ?: return
        fun mayKeep() = mayKeepFrame(coordinator.pictureProtected, coordinator.lastProtectedAt, SystemClock.elapsedRealtime())
        if (!keepScreens || !mayKeep()) return
        val frame = withTimeoutOrNull(500) { copyFrame(view) } ?: return
        if (!mayKeep()) return // told during the copy
        keptAt[0] = SystemClock.elapsedRealtime()
        // Not cancelled by the menu closing: what is saved is always looked at again.
        withContext(NonCancellable + Dispatchers.IO) {
            previews.saveSnapshot(id, frame)
            if (!mayKeep()) previews.deleteSnapshot(id) // told while it was saved
        }
    }
    val blocked = stats?.contentBlocked == true
    LaunchedEffect(blocked) {
        val kept = keptAt[0] ?: return@LaunchedEffect
        if (blocked && SystemClock.elapsedRealtime() - kept < WARNING_LATE_MS) streamed[0]?.let { withContext(Dispatchers.IO) { previews.deleteSnapshot(it.first) } }
    }
    LaunchedEffect(menu) { if (menu) keepLastScreen() }
    LaunchedEffect(state.isOver) {
        if (state.isOver) {
            keepLastScreen()
            saveSession() // before the Consoles screen comes back and reads it
            onEnded()
        }
    }
    BackHandler { if (adjusting) endAdjust() else menu = !menu }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            // Sized and moved by the user's picture settings, in layout, so the SurfaceView's own surface follows; smaller
            // than the screen it stays centred before the offset.
            modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
                val w = constraints.maxWidth * picture.size / PictureOffset.FULL
                val h = constraints.maxHeight * picture.size / PictureOffset.FULL
                val p = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    p.place((constraints.maxWidth - w) / 2 + w * picture.x / 1000, (constraints.maxHeight - h) / 2 + h * picture.y / 1000)
                }
            }.testTag(STREAM_SURFACE_TAG),
            factory = { context ->
                SurfaceView(context).apply {
                    surfaceView[0] = this
                    keepScreenOn = true
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            coordinator.setSurface(holder.surface)
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            coordinator.setSurface(null)
                        }
                    })
                }
            },
        )
        when (val s = state) {
            is SessionState.Connecting -> Status(stringResource(R.string.session_connecting, s.console.name))
            is SessionState.Reconnecting -> Status(stringResource(R.string.session_reconnecting, s.attempt))
            is SessionState.Stopping -> Status(stringResource(R.string.session_stopping))
            else -> Unit
        }
        BlockedBanner(blocked)
        (state as? SessionState.AwaitingLoginPin)?.let {
            LoginPinPrompt(
                retry = it.retry,
                onSubmit = coordinator::submitLoginPin,
                onCancel = { coordinator.cancelLoginPin() },
            )
        }
        if (adjusting) {
            PictureAdjust(
                picture, resizing,
                onMove = { dx, dy -> picture = if (resizing) picture.resized((dx - dy).sign * PictureOffset.SIZE_STEP) else picture.moved(dx, dy) },
                onDone = ::endAdjust,
            )
        }
        if (menu) {
            StreamMenu(
                stats, pads, muted, onResume = { menu = false }, onDisconnect = { coordinator.stop() },
                onToggleMute = { coordinator.setMuted(!muted) },
                onAdjustPicture = { menu = false; resizing = false; adjusting = true },
                onResizePicture = { menu = false; resizing = true; adjusting = true },
                onResetPicture = { picture = PictureOffset(); pictureStore.savePicture(picture) }.takeIf { picture != PictureOffset() },
                // Only a streaming session can carry the request.
                onRest = coordinator::gotoBed.takeIf { state is SessionState.Streaming },
                isPs5 = (state as? SessionState.Streaming)?.console?.isPs5 == true,
                restMayTurnOff = (state as? SessionState.Streaming)?.console?.let(::restMayTurnOff) == true,
                // A short click on one half: the menu has released the pads, so the touchpad alone goes, then nothing.
                onTouchpad = { left ->
                    scope.launch {
                        send(ControllerState.touchpadClick(left))
                        delay(TAP_MS)
                        send(ControllerState.IDLE)
                    }
                },
                onPs = { long -> pressPs(if (long) LONG_PRESS_MS else TAP_MS) },
            )
        }
    }
}

// shortcut: not measured on a console. How long after a protected picture the console may still say so.
private const val WARNING_LATE_MS = 2_000L

/**
 * The console cannot show this screen (a streaming app, say): a banner at the top centre when that starts, for 6 s or
 * until it ends ([BlockedNotice]); the picture stays visible under it.
 */
@Composable
internal fun BlockedBanner(blocked: Boolean) {
    val notice = remember { BlockedNotice() }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(blocked) {
        notice.update(blocked, SystemClock.uptimeMillis())
        var left = notice.remainingMs(SystemClock.uptimeMillis())
        shown = left > 0
        while (left > 0) {
            delay(left)
            left = notice.remainingMs(SystemClock.uptimeMillis())
        }
        shown = false
    }
    if (!shown) return
    val colors = OrbisTheme.colors
    Box(Modifier.fillMaxSize().padding(top = 32.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.widthIn(max = 560.dp).background(colors.glassRaised, MaterialTheme.shapes.large).edged(colors, MaterialTheme.shapes.large).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OrbisIcons.themed(OrbisIcons.Info), contentDescription = null, Modifier.size(22.dp), tint = colors.info.takeOrElse { colors.textMuted })
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.session_content_blocked), color = colors.text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
internal fun Status(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = OrbisTheme.colors.text, style = MaterialTheme.typography.titleLarge)
    }
}

/** [onRest] asks the console to enter rest mode and is null when that is not possible; false when the request failed. */
@Composable
internal fun StreamMenu(
    stats: StreamStats?,
    pads: List<GamepadInfo>,
    muted: Boolean,
    onResume: () -> Unit,
    onDisconnect: () -> Unit,
    onToggleMute: () -> Unit,
    onAdjustPicture: () -> Unit,
    onResizePicture: () -> Unit,
    onResetPicture: (() -> Unit)?,
    onRest: (() -> Boolean)?,
    onTouchpad: (left: Boolean) -> Unit = {},
    onPs: (long: Boolean) -> Unit = {},
    isPs5: Boolean = false,
    restMayTurnOff: Boolean = false,
) {
    val resumeFocus = remember { FocusRequester() }
    val restFocus = remember { FocusRequester() }
    var confirmRest by remember { mutableStateOf(false) }
    var restAsked by remember { mutableStateOf(false) }
    var restFailed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { resumeFocus.requestFocus() }
    if (confirmRest) {
        RestConfirmation(
            isPs5,
            restMayTurnOff,
            onCancel = { confirmRest = false },
            onConfirm = { confirmRest = false; restFailed = onRest?.invoke() != true },
        )
        return
    }
    // Coming back from the confirmation (this runs each time the menu reappears) focus lands on Rest mode again.
    LaunchedEffect(Unit) { if (restAsked) (if (onRest != null) restFocus else resumeFocus).requestFocus() }
    var onPsButton by remember { mutableStateOf(false) }
    var showStats by rememberSaveable { mutableStateOf(false) }
    val overscan = overscanPadding()
    // A player overlay: a bottom scrim with one row of actions over the paused picture, Resume focused; the numbers in a
    // small panel at the top right, only when asked for.
    val title = stringResource(R.string.stream_menu_title)
    val longPress = stringResource(R.string.stream_ps_long)
    Box(Modifier.fillMaxSize().semantics { paneTitle = title }.testTag(STREAM_MENU_TAG)) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.45f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))))
        if (showStats) StreamStatsPanel(stats, pads, Modifier.align(Alignment.TopEnd).padding(overscan))
        Column(Modifier.align(Alignment.BottomStart).padding(overscan), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
            if (restFailed) Text(stringResource(R.string.stream_rest_failed), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(if (onPsButton) R.string.stream_ps_hint else R.string.stream_controller_hint), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = if (OrbisTheme.colors.own) 8.dp else 12.dp, vertical = 4.dp), // room for the focused one to grow, and for a theme's ring
                horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                OverlayButton(OrbisIcons.Play, R.string.stream_resume, onResume, Modifier.focusRequester(resumeFocus), main = true)
                // PS2 classics on the PS4 read the left half as Select and the right half as Start.
                OverlayButton(OrbisIcons.Touchpad, R.string.stream_touchpad_left, { onTouchpad(true) })
                OverlayButton(OrbisIcons.Touchpad, R.string.stream_touchpad_right, { onTouchpad(false) })
                OverlayButton(OrbisIcons.PadHome, R.string.stream_ps, { onPs(false) }, Modifier.onFocusChanged { onPsButton = it.isFocused }.semantics { onLongClick(longPress, null) }, onLongClick = { onPs(true) })
                OverlayButton(if (muted) OrbisIcons.VolumeOff else OrbisIcons.VolumeOn, if (muted) R.string.stream_unmute else R.string.stream_mute, onToggleMute)
                OverlayButton(OrbisIcons.Move, R.string.stream_picture, onAdjustPicture)
                OverlayButton(OrbisIcons.Scale, R.string.stream_picture_size, onResizePicture)
                onResetPicture?.let { OverlayButton(OrbisIcons.Reset, R.string.stream_picture_reset, it) }
                if (onRest != null) OverlayButton(OrbisIcons.Moon, R.string.stream_rest, { confirmRest = true; restAsked = true }, Modifier.focusRequester(restFocus))
                OverlayButton(OrbisIcons.Stats, R.string.stream_stats, { showStats = !showStats })
                OverlayButton(OrbisIcons.Exit, R.string.stream_disconnect, onDisconnect)
            }
        }
    }
}

@Composable
private fun OverlayButton(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = false, onLongClick: (() -> Unit)? = null) {
    // Icons only, the focused one with its word too, so the whole row fits one line in every language and size.
    var focused by remember { mutableStateOf(false) }
    val text = stringResource(label)
    OrbisButton(onClick = onClick, modifier = modifier.onFocusChanged { focused = it.isFocused }, main = main, onLongClick = onLongClick) {
        Icon(OrbisIcons.themed(icon), contentDescription = if (focused) null else text, Modifier.size(20.dp))
        if (focused) {
            Spacer(Modifier.width(10.dp))
            Text(text, maxLines = 1)
        }
    }
}

/** The stream's numbers, one short line each in tabular figures, in a raised panel no wider than 280 dp. */
@Composable
private fun StreamStatsPanel(stats: StreamStats?, pads: List<GamepadInfo>, modifier: Modifier = Modifier) {
    val unavailable = stringResource(R.string.stat_unavailable)
    val style = MaterialTheme.typography.bodySmall.figures()
    @Composable fun Stat(text: String) = Text(text, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Column(
        modifier.widthIn(max = 280.dp).panel(OrbisTheme.colors, MaterialTheme.shapes.large).padding(Spacing.Large).testTag(STREAM_STATS_TAG),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Stat(stringResource(R.string.stat_resolution, stats?.let { "${it.width}×${it.height}" } ?: unavailable))
        Stat(stringResource(R.string.stat_fps, stats?.fps?.let { "%.0f".format(it) } ?: unavailable))
        Stat(stringResource(R.string.stat_bitrate, stats?.bitrateMbps?.let { "%.1f Mbit/s".format(it) } ?: unavailable))
        Stat(stringResource(R.string.stat_packet_loss, stats?.packetLoss?.let { "%.1f %%".format(it * 100) } ?: unavailable))
        Stat(stringResource(R.string.stat_rtt, stats?.connectRttMs?.let { "%.0f ms".format(it) } ?: unavailable))
        Stat(if (pads.isEmpty()) stringResource(R.string.session_no_controller) else stringResource(R.string.session_controller_ready, pads.joinToString { it.name }))
        Text(stringResource(R.string.stat_latency_unavailable), style = MaterialTheme.typography.labelSmall, color = OrbisTheme.colors.textMuted)
    }
}

internal const val STREAM_STATS_TAG = "stream_stats"

/**
 * Moving the picture with the D-pad, over the live stream: each press moves it by [PictureOffset.STEP] thousandths.
 * With [resizing], Up and Right make it bigger, Down and Left smaller, by [PictureOffset.SIZE_STEP]. OK or Back ends it.
 * Controllers do not reach the console meanwhile.
 */
@Composable
private fun PictureAdjust(picture: PictureOffset, resizing: Boolean, onMove: (Int, Int) -> Unit, onDone: () -> Unit) {
    val doneFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { doneFocus.requestFocus() }
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val step = PictureOffset.STEP
            val move = when (event.key) {
                Key.DirectionLeft -> -step to 0
                Key.DirectionRight -> step to 0
                Key.DirectionUp -> 0 to -step
                Key.DirectionDown -> 0 to step
                else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) onMove(move.first, move.second)
            true
        }.testTag(PICTURE_ADJUST_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(380.dp).background(OrbisTheme.colors.run { if (own) panelAlt.copy(alpha = 0.94f) else panelAlt }, MaterialTheme.shapes.large).edged(OrbisTheme.colors, MaterialTheme.shapes.large)
                .padding(Spacing.XLarge),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            if (resizing) {
                Text(stringResource(R.string.stream_picture_size), style = MaterialTheme.typography.titleMedium.asTitle())
                Text(stringResource(R.string.stream_picture_size_hint))
                Text(stringResource(R.string.stream_picture_size_value, "${picture.size / 10} %"))
            } else {
                Text(stringResource(R.string.stream_picture), style = MaterialTheme.typography.titleMedium.asTitle())
                Text(stringResource(R.string.stream_picture_hint))
                Text(stringResource(R.string.stream_picture_values, "%+.1f %%".format(picture.x / 10f), "%+.1f %%".format(picture.y / 10f)))
            }
            OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(doneFocus)) { Text(stringResource(R.string.stream_picture_done)) }
        }
    }
}

/** What some users report of a PS5 on firmware 14.00 or newer: it turned itself off in rest mode. Not said when it is not known. */
internal fun restMayTurnOff(console: Console) =
    console.isPs5 && console.systemVersion.length == 8 && (console.systemVersion.toIntOrNull() ?: 0) >= 14_000_000

/** Rest mode ends the game unsaved: asked first, with Cancel focused so a stray Center press does nothing. */
@Composable
private fun RestConfirmation(isPs5: Boolean, mayTurnOff: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    BackHandler(onBack = onCancel)
    Box(Modifier.fillMaxSize().padding(overscanPadding()), contentAlignment = Alignment.Center) {
        TextOverButtons(
            Modifier.width(if (mayTurnOff) 720.dp else 460.dp).panel(OrbisTheme.colors, MaterialTheme.shapes.large, raised = true).cautioned()
                .padding(Spacing.XLarge).testTag(REST_CONFIRM_TAG),
            Spacing.Medium,
            text = {
                Text(stringResource(R.string.stream_rest_title), style = MaterialTheme.typography.headlineSmall.asTitle())
                Text(stringResource(R.string.stream_rest_body))
                if (isPs5) Text(stringResource(R.string.stream_rest_ps5))
                if (mayTurnOff) Text(stringResource(R.string.stream_rest_ps5_14))
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                OrbisButton(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) {
                    Text(stringResource(R.string.stream_rest_cancel))
                }
                OrbisButton(onClick = onConfirm, main = true) { Text(stringResource(R.string.stream_rest)) }
            }
        }
    }
}

/**
 * The console asked for its 4-digit sign-in passcode and none stored (or the stored one) worked: the user types it on
 * the keypad. The digits are masked; the stored passcode is never shown. A typed passcode is sent and never saved
 * (REGISTRATION_TRANSFER.md §8.3). [onSubmit] gets a fresh char array the coordinator wipes.
 */
@Composable
internal fun LoginPinPrompt(retry: Boolean, onSubmit: (CharArray) -> Unit, onCancel: () -> Unit) {
    var digits by remember { mutableStateOf("") }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstKey.requestFocus() }
    BackHandler(onBack = onCancel)
    Box(Modifier.fillMaxSize().background(OrbisTheme.colors.background.copy(alpha = 0.88f)).padding(overscanPadding()), contentAlignment = Alignment.Center) {
        Column(
            Modifier.panel(OrbisTheme.colors, MaterialTheme.shapes.large, raised = true).padding(Spacing.XLarge).testTag(LOGIN_PIN_TAG),
            verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.session_login_pin_title), style = MaterialTheme.typography.headlineSmall.asTitle())
            if (retry) ToneText(stringResource(R.string.session_login_pin_retry), OrbisTheme.colors.error) else Text(stringResource(R.string.session_login_pin_body), color = OrbisTheme.colors.text)
            NumericKeypad(
                value = digits,
                onValueChange = { digits = it },
                onConfirm = { if (digits.length == 4) { onSubmit(digits.toCharArray()); digits = "" } },
                maxLength = 4,
                firstKeyFocus = firstKey,
                mask = true,
            )
            OrbisButton(onClick = onCancel) { Text(stringResource(R.string.stream_disconnect)) }
        }
    }
}

/** Every connected gamepad and what this app can really do with it. */
@Composable
fun ControllersScreen(pads: List<GamepadInfo>, layouts: Map<Int, ButtonLayout>, onDone: () -> Unit) {
    val firstFocus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val scroll = rememberScrollState()
    // Scrolls, so the D-pad brings every card into view; the top padding leaves room for a focused card's growth.
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        PageTitle(stringResource(R.string.controllers_title), Sign.Settings)
        // Under the title, not a footer: how the stream menu opens is the one thing to know before the cards.
        Text(stringResource(R.string.controllers_menu_hint), Modifier.widthIn(max = 720.dp), style = type.bodyLarge, color = colors.textMuted)
        if (pads.isEmpty()) Text(stringResource(R.string.controllers_none))
        pads.forEachIndexed { index, pad ->
            val shape = MaterialTheme.shapes.medium
            // A card: seven lines of text. Focusable only so the D-pad can reach and scroll to each entry; it opens nothing.
            OrbisCard(onClick = {}, modifier = (if (index == 0) Modifier.focusRequester(firstFocus).showsPageTop(scroll) else Modifier).fillMaxWidth(RowWidth)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val buttons = layouts[pad.id] ?: ButtonLayout.Android
                    Text("${pad.name} · ${stringResource(pad.profile.family.labelRes())}", style = type.titleSmall, color = colors.text)
                    Text("%04X:%04X".format(pad.profile.vendorId, pad.profile.productId), style = type.labelSmall.mono(), color = colors.textMuted)
                    Text(stringResource(R.string.capability_sent_as_ds4), Modifier.padding(top = 6.dp), style = type.bodySmall)
                    Text(stringResource(R.string.capability_buttons, stringResource(buttons.labelRes())), style = type.bodySmall)
                    Text(stringResource(R.string.capability_rumble, yesNo(pad.hasRumble)), style = type.bodySmall)
                    Text(stringResource(R.string.capability_analog_triggers, yesNo(pad.axisLayout(buttons).hasAnalogTriggers)), style = type.bodySmall)
                    Text(stringResource(R.string.capability_unverified), style = type.labelSmall, color = colors.textMuted)
                }
            }
        }
        OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(doneFocus)) { Text(stringResource(R.string.controllers_done)) }
    }
    // Focus is never left nowhere: the first controller, or Done when there is none.
    LaunchedEffect(pads.isNotEmpty()) { (if (pads.isNotEmpty()) firstFocus else doneFocus).requestFocus() }
}

@Composable
private fun yesNo(value: Boolean) = stringResource(if (value) R.string.yes else R.string.no)

// 8 of the 12 columns, as Settings' rows.
private const val RowWidth = 8f / 12f

private const val TAP_MS = 150L

// shortcut: not measured on a console. How long PS has to be held for its long press.
private const val LONG_PRESS_MS = 1_500L

const val STREAM_SURFACE_TAG = "stream_surface"
const val STREAM_MENU_TAG = "stream_menu"
const val REST_CONFIRM_TAG = "rest_confirm"
const val PICTURE_ADJUST_TAG = "picture_adjust"
const val LOGIN_PIN_TAG = "login_pin"
