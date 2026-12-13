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
import io.github.nosferatuzodd7.orbislinktv.remoteplay.session.EndReason
import io.github.nosferatuzodd7.orbislinktv.session.StreamInput
import io.github.nosferatuzodd7.orbislinktv.ui.OrbisLinkTvApp
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSizeStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val store = remember { UiSizeStore.create(applicationContext) }
            var uiSize by remember { mutableStateOf(store.load()) }
            OrbisLinkTvTheme(uiSize) {
                OrbisLinkTvApp(uiSize = uiSize, onUiSizeChange = { uiSize = it; store.save(it) })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        RemotePlaySession.controllers(this).start()
    }

    // Home, another app, or the TV going to sleep: the session ends explicitly, it never runs on unseen
    // (docs/architecture.md §5). Coming back shows the pre-session screen with how it ended.
    override fun onStop() {
        RemotePlaySession.coordinator(this).stop(EndReason.AppBackgrounded)
        RemotePlaySession.controllers(this).stop()
        super.onStop()
    }

    // During a stream, gamepad input goes to the console before anything else sees it (StreamInput decides).
    // RestrictedApi: a false positive, super is the public Activity.dispatchKeyEvent that androidx.core re-declares.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = StreamInput.active?.onKey(event) == true || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        StreamInput.active?.onMotion(event) == true || super.dispatchGenericMotionEvent(event)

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
