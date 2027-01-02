// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.settings

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ButtonLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerManager
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputNormalizer
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.PadButton
import io.github.nosferatuzodd7.orbislinktv.session.CapturePointer
import io.github.nosferatuzodd7.orbislinktv.session.ControllerTestInput
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageTitle
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.mono
import kotlinx.coroutines.delay

private data class KeyReading(val device: String, val keyCode: Int, val scanCode: Int, val layout: ButtonLayout, val button: PadButton?)

/**
 * Shows what the app reads from each gamepad key and what the stream would send, so the layout and the analog
 * triggers can be checked on the TV. While open it takes every gamepad key and motion, so nothing navigates; the TV
 * remote's Back, or Circle held for about a second, leaves.
 */
@Composable
fun ControllerTestScreen(controllers: ControllerManager, onDone: () -> Unit) {
    var reading by remember { mutableStateOf<KeyReading?>(null) }
    var sent by remember { mutableStateOf(ControllerState.IDLE) }
    var circleHeld by remember { mutableStateOf(false) }
    DisposableEffect(controllers) {
        controllers.releaseAll()
        ControllerTestInput.active = ControllerTestInput(
            onKey = { event ->
                InputNormalizer.isGamepadSource(event.source).also { gamepad ->
                    if (!gamepad) return@also
                    val button = controllers.buttonOf(event)
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        val pad = controllers.controllers.value.firstOrNull { it.id == event.deviceId }
                        reading = KeyReading(
                            pad?.name ?: event.device?.name.orEmpty(), event.keyCode, event.scanCode,
                            pad?.let(controllers::layoutOf) ?: ButtonLayout.Android, button,
                        )
                    }
                    if (button == PadButton.Circle) circleHeld = event.action == KeyEvent.ACTION_DOWN
                    controllers.onKeyEvent(event)
                    sent = controllers.state
                }
            },
            // A gamepad's sticks, or a Sony touchpad's click (shown as Touchpad in what the stream would send).
            onMotion = { event ->
                controllers.onMotionEvent(event).also { if (it) sent = controllers.state } || InputNormalizer.isGamepadSource(event.source)
            },
        )
        onDispose {
            ControllerTestInput.active = null
            controllers.releaseAll()
        }
    }
    CapturePointer()
    LaunchedEffect(circleHeld) {
        if (circleHeld) {
            delay(HOLD_TO_LEAVE_MS)
            onDone()
        }
    }

    val done = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().testTag(CONTROLLER_TEST_TAG), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        PageTitle(stringResource(R.string.controller_test_title), Sign.Settings)
        Text(stringResource(R.string.controller_test_hint), style = MaterialTheme.typography.bodySmall)
        val key = reading
        if (key == null) {
            Text(stringResource(R.string.controller_test_nothing))
        } else {
            Text(stringResource(R.string.controller_test_key, key.device, KeyEvent.keyCodeToString(key.keyCode), key.scanCode))
            Text(
                stringResource(
                    R.string.controller_test_button,
                    stringResource(key.layout.labelRes()),
                    key.button?.let { padButtonLabel(it) } ?: stringResource(R.string.controller_test_none),
                ),
            )
        }
        // The touchpad with the half its finger is on, so a left or right click can be checked on the pad itself.
        val touchSide = sent.touch?.let { stringResource(if (it.isLeft) R.string.pad_touchpad_left else R.string.pad_touchpad_right) }
        val pressed = PadButton.entries.filter { it.bit != 0 && sent.isPressed(it.bit) }
            .map { if (it == PadButton.Touchpad && touchSide != null) touchSide else padButtonLabel(it) }
        val line = (pressed + "L2 ${sent.l2}" + "R2 ${sent.r2}" + "L (${sent.leftX}, ${sent.leftY})" + "R (${sent.rightX}, ${sent.rightY})").joinToString(" · ")
        Text(stringResource(R.string.controller_test_sends, line), style = MaterialTheme.typography.bodyMedium.mono())
        OrbisButton(onClick = onDone, modifier = Modifier.focusRequester(done)) { Text(stringResource(R.string.controllers_done)) }
    }
    LaunchedEffect(Unit) { done.requestFocus() }
}

private const val HOLD_TO_LEAVE_MS = 1_000L

const val CONTROLLER_TEST_TAG = "controller_test"

fun ButtonLayout.labelRes() = when (this) {
    ButtonLayout.Android -> R.string.pad_layout_name_android
    ButtonLayout.Generic -> R.string.pad_layout_name_generic
}

/** The button's name; the face buttons with a word next to the symbol, which a TV font may not have. */
@Composable
fun padButtonLabel(button: PadButton): String = when (button) {
    PadButton.Cross -> stringResource(R.string.pad_cross)
    PadButton.Circle -> stringResource(R.string.pad_circle)
    PadButton.Square -> stringResource(R.string.pad_square)
    PadButton.Triangle -> stringResource(R.string.pad_triangle)
    PadButton.Touchpad -> stringResource(R.string.pad_touchpad)
    PadButton.DpadUp -> stringResource(R.string.pad_dpad_up)
    PadButton.DpadDown -> stringResource(R.string.pad_dpad_down)
    PadButton.DpadLeft -> stringResource(R.string.pad_dpad_left)
    PadButton.DpadRight -> stringResource(R.string.pad_dpad_right)
    else -> button.name // L1, R1, L2, R2, Create, Options, L3, R3, PS: as printed on the pad
}
