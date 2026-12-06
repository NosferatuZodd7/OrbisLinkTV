package io.github.nosferatuzodd7.orbislinktv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.nosferatuzodd7.orbislinktv.ui.OrbisLinkTvApp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OrbisLinkTvTheme { OrbisLinkTvApp() } }
    }

    // Gamepad keys the screens leave unhandled. A (Cross) confirms like the remote's Center: tv-material clickables
    // accept only Center, Enter and NumPad Enter. B (Circle) is Back, through the same dispatcher as the system Back.
    // The system's own key fallbacks do this on many devices, but only where the controller's key character map
    // defines them, so it is done here for every controller. The left stick needs nothing: Compose leaves joystick
    // motion unhandled and the system turns it into D-pad keys. L1/R1 are in OrbisLinkTvApp.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> window.decorView.dispatchKeyEvent(event.withKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        KeyEvent.KEYCODE_BUTTON_B -> true
        else -> super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> window.decorView.dispatchKeyEvent(event.withKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        KeyEvent.KEYCODE_BUTTON_B -> true.also { if (!event.isCanceled) onBackPressedDispatcher.onBackPressed() }
        else -> super.onKeyUp(keyCode, event)
    }
}

private fun KeyEvent.withKeyCode(keyCode: Int) =
    KeyEvent(downTime, eventTime, action, keyCode, repeatCount, metaState, deviceId, scanCode, flags, source)
