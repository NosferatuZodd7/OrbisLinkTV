package io.github.nosferatuzodd7.orbislinktv.ui.nova

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.nova.NovaErrorCode
import io.github.nosferatuzodd7.orbislinktv.nova.NovaState
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.NumericKeypad
import io.github.nosferatuzodd7.orbislinktv.ui.theme.MonoFamily
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisColors
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.panel

@Composable
fun NovaRoute(viewModel: NovaViewModel, consoleName: String, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val connection by viewModel.connection.collectAsState()
    NovaScreen(consoleName, state, connection, viewModel::pair, viewModel::submitCode, viewModel::refresh, viewModel::start, onDone)
}

/**
 * The experimental NOVA page of a console: its connection state, then pairing (Pair, then the 6-digit code on the
 * keypad), or once logged in what the Bridge reports and the latest events. Read-only. Every step keeps one focused
 * control and no control is ever disabled, so the focus never falls to the side rail; Back leaves the page (the
 * NavHost) and the console page puts the focus back on NOVA.
 */
@Composable
fun NovaScreen(
    consoleName: String,
    state: NovaUiState,
    connection: NovaState,
    onPair: () -> Unit,
    onSubmitCode: (String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = OrbisTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.step) { focus.requestFocus() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.nova_title, consoleName), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.nova_experimental), style = MaterialTheme.typography.labelMedium, color = colors.warn)
        }
        ConnectionLine(connection, colors)
        state.error?.let { ErrorText(stringResource(it.messageRes(state.step))) }
        when (state.step) {
            NovaStep.Connecting -> {
                Text(stringResource(R.string.nova_connecting))
                OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(focus)) { Text(stringResource(R.string.payloads_back)) }
            }
            NovaStep.Unpaired -> {
                Text(stringResource(R.string.nova_pair_help))
                OrbisButton(onClick = onPair, modifier = Modifier.focusRequester(focus), primary = true) {
                    Text(stringResource(R.string.nova_pair))
                }
            }
            NovaStep.EnterCode -> {
                var code by remember { mutableStateOf("") }
                Text(stringResource(R.string.nova_code_help))
                // The code is single-use: it does not stay on the keypad after the attempt.
                NumericKeypad(code, { code = it }, { onSubmitCode(code); code = "" }, maxLength = 6, firstKeyFocus = focus)
            }
            NovaStep.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                    StatusPanel(state.status, colors)
                    OrbisButton(onClick = onRefresh, modifier = Modifier.focusRequester(focus)) { Text(stringResource(R.string.nova_refresh)) }
                }
                EventsPanel(state.events, colors, Modifier.weight(1f))
            }
            NovaStep.Failed -> OrbisButton(onClick = onRetry, modifier = Modifier.focusRequester(focus)) {
                Text(stringResource(R.string.payloads_retry))
            }
        }
    }
}

@Composable
private fun ConnectionLine(connection: NovaState, colors: OrbisColors) {
    val (label, dot) = when (connection) {
        NovaState.Disconnected -> R.string.nova_state_disconnected to colors.textMuted
        NovaState.Connecting -> R.string.nova_state_connecting to colors.warn
        NovaState.Connected, NovaState.Paired -> R.string.nova_state_connected to colors.warn
        is NovaState.Pairing -> R.string.nova_state_pairing to colors.warn
        NovaState.LoggingIn -> R.string.nova_state_logging_in to colors.warn
        is NovaState.Ready -> R.string.nova_state_ready to colors.ok
        is NovaState.Failed -> R.string.nova_state_failed to colors.error
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = colors.textMuted)
    }
}

@Composable
private fun StatusPanel(status: NovaStatus, colors: OrbisColors) {
    val missing = stringResource(R.string.nova_unknown)
    val uptime = status.uptimeMs?.let { stringResource(R.string.nova_uptime_value, it / 3_600_000, it / 60_000 % 60) }
    val health = status.health?.let { h -> healthLabel(h)?.let { stringResource(it) } ?: h }
    Column(
        Modifier.fillMaxWidth().panel(colors, MaterialTheme.shapes.medium).padding(Spacing.Large),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.nova_status_title), style = MaterialTheme.typography.titleSmall)
        StatusRow(R.string.nova_health, health ?: missing, healthColor(status.health, colors))
        StatusRow(R.string.nova_firmware, status.firmware ?: missing, mono = status.firmware != null)
        StatusRow(R.string.nova_platform, status.platform ?: missing)
        StatusRow(R.string.nova_bridge, status.bridgeVersion ?: missing, mono = status.bridgeVersion != null)
        StatusRow(R.string.nova_provider, status.provider ?: missing)
        StatusRow(R.string.nova_uptime, uptime ?: missing)
        StatusRow(R.string.nova_connections, status.connections?.toString() ?: missing)
    }
}

@Composable
private fun StatusRow(label: Int, value: String, color: Color = Color.Unspecified, mono: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        Text(stringResource(label), Modifier.width(150.dp), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
        Text(value, style = if (mono) MonoValue else MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The latest events first; not focusable (nothing to open), so the focus stays on Refresh. */
@Composable
private fun EventsPanel(events: List<NovaEventLine>, colors: OrbisColors, modifier: Modifier) {
    Column(
        modifier.panel(colors, MaterialTheme.shapes.medium).padding(Spacing.Large),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.nova_events_title), style = MaterialTheme.typography.titleSmall)
        if (events.isEmpty()) Text(stringResource(R.string.nova_events_empty), style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
        events.forEach { e ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                Text(e.time, style = MonoValue, color = colors.textMuted)
                Text(e.name, style = MaterialTheme.typography.bodySmall)
                if (e.detail.isNotEmpty()) {
                    Text(e.detail, style = MaterialTheme.typography.bodySmall, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val MonoValue = TextStyle(fontFamily = MonoFamily, fontSize = 13.sp)

private fun healthLabel(health: String) = when (health) {
    "ok" -> R.string.nova_health_ok
    "degraded" -> R.string.nova_health_degraded
    "failing" -> R.string.nova_health_failing
    else -> null
}

private fun healthColor(health: String?, c: OrbisColors) = when (health) {
    "ok" -> c.ok
    "degraded" -> c.warn
    "failing" -> c.error
    else -> Color.Unspecified
}

/** What an error means where it happened: a wrong code, an expired pairing, a pairing the console dropped, no answer. */
internal fun NovaErrorCode.messageRes(step: NovaStep) = when {
    step == NovaStep.EnterCode -> R.string.nova_error_wrong_code
    step == NovaStep.Unpaired && this == NovaErrorCode.NOT_FOUND -> R.string.nova_error_expired
    step == NovaStep.Unpaired -> R.string.nova_error_unpaired
    this == NovaErrorCode.UNSUPPORTED_VERSION -> R.string.nova_error_version
    this == NovaErrorCode.TRANSPORT_ERROR || this == NovaErrorCode.DEADLINE_EXCEEDED || this == NovaErrorCode.SESSION_EXPIRED ->
        R.string.nova_error_unreachable
    else -> R.string.nova_error_other
}
