package io.github.nosferatuzodd7.orbislinktv

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputNormalizer
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.PadButton
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.session.ControllerTestInput
import io.github.nosferatuzodd7.orbislinktv.session.PreviewStore
import io.github.nosferatuzodd7.orbislinktv.session.StreamInput
import io.github.nosferatuzodd7.orbislinktv.ui.OrbisLinkTvApp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.AppearanceStore
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSizeStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val store = remember { UiSizeStore.create(applicationContext) }
            val looks = remember { AppearanceStore.create(applicationContext) }
            val previews = remember { PreviewStore.create(applicationContext) }
            var uiSize by remember { mutableStateOf(store.load()) }
            var appearance by remember { mutableStateOf(looks.load()) }
            OrbisLinkTvTheme(uiSize, appearance) {
                OrbisLinkTvApp(
                    uiSize = uiSize,
                    onUiSizeChange = { uiSize = it; store.save(it) },
                    appearance = appearance,
                    onAppearanceChange = { previews.onAppearanceChange(appearance, it); appearance = it; looks.save(it) },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        RemotePlaySession.controllers(this).start()
    }

    // Home, another app, or the TV going to sleep: the session ends explicitly, it never runs on unseen
    // (docs/architecture.md §5). Coming back shows the billboard with how it ended.
    override fun onStop() {
        RemotePlaySession.coordinator(this).stop(EndReason.AppBackgrounded)
        RemotePlaySession.controllers(this).stop()
        super.onStop()
    }

    // The assistant or the TV's quick settings over the app: the sticks and triggers let go there are never told here.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) RemotePlaySession.controllers(this).releaseAll()
    }

    // A controller test screen sees every gamepad key first; then a Sony pad waiting for its calibration (PadLayouts)
    // takes its buttons; during a stream, gamepad input goes to the console before anything else sees it (StreamInput).
    // RestrictedApi: a false positive, super is the public Activity.dispatchKeyEvent that androidx.core re-declares.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val taken = ControllerTestInput.active?.onKey(event) == true ||
            RemotePlaySession.padLayouts(this).onKey(event, RemotePlaySession.controllers(this).controllers.value) ||
            !stillPressedHere(event) && StreamInput.active?.onKey(event) == true
        if (taken && crossOrCircle(event) == PadButton.Cross) crossPressed = false
        return taken || super.dispatchKeyEvent(event)
    }

    /** Whether the Cross held now was pressed here: one held since the game (a passcode prompt opened) presses nothing. */
    private var crossPressed = false

    /** A Cross held since a screen (the stream menu's PS button) only repeats: it is the game's when it is pressed again. */
    private fun stillPressedHere(event: KeyEvent) = crossPressed && event.repeatCount > 0 && crossOrCircle(event) == PadButton.Cross

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        ControllerTestInput.active?.onMotion(event) == true ||
            StreamInput.active?.onMotion(event) == true ||
            super.dispatchGenericMotionEvent(event)

    // A Sony pad's touchpad (its own device with hid-playstation) can send its click as a pointer's down and up: during a
    // stream or the controller test those go to the console too. Any other pointer is left alone (ControllerManager).
    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        ControllerTestInput.active?.onMotion(event) == true ||
            StreamInput.active?.onMotion(event) == true ||
            super.dispatchTouchEvent(event)

    // Gamepad keys the screens leave unhandled, read with the pad's layout (Settings > PlayStation buttons). Cross
    // confirms like the remote's Center: tv-material clickables accept only Center, Enter and NumPad Enter. Circle is
    // Back, through the same dispatcher as the system Back. Every other gamepad button is taken and does nothing, and
    // so is Cross even when nothing takes its Center: left unhandled, the key character map fallbacks would act on them
    // (Generic.kcm turns BUTTON_B, Cross on a generic-layout DualSense, into Back and BUTTON_C, its Circle, into Center).
    // D-pad keys and the remote's keys go on as before. The left stick needs nothing: Compose leaves joystick motion
    // unhandled and the system turns it into D-pad keys. L1/R1 are in OrbisLinkTvApp.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (crossOrCircle(event)) {
        PadButton.Cross -> true.also {
            if (event.repeatCount == 0) crossPressed = true
            if (crossPressed) window.decorView.dispatchKeyEvent(event.withKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        }
        PadButton.Circle -> true.also { event.startTracking() }
        else -> isGamepadButton(event) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = when (crossOrCircle(event)) {
        PadButton.Cross -> true.also {
            if (crossPressed) window.decorView.dispatchKeyEvent(event.withKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
            crossPressed = false
        }
        // Only a press that started here: not the release of a Circle a screen took (held to leave the controller test).
        PadButton.Circle -> true.also { if (event.isTracking && !event.isCanceled) onBackPressedDispatcher.onBackPressed() }
        else -> isGamepadButton(event) || super.onKeyUp(keyCode, event)
    }

    // From any device: a remote's A and B keys work as before.
    private fun crossOrCircle(event: KeyEvent) =
        RemotePlaySession.controllers(this).buttonOf(event).takeIf { it == PadButton.Cross || it == PadButton.Circle }

    private fun isGamepadButton(event: KeyEvent) = InputNormalizer.isGamepadSource(event.source) && KeyEvent.isGamepadButton(event.keyCode)
}

private fun KeyEvent.withKeyCode(keyCode: Int) =
    KeyEvent(downTime, eventTime, action, keyCode, repeatCount, metaState, deviceId, scanCode, flags, source)
