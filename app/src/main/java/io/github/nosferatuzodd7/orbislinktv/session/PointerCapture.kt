// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.isCapturedTouchpad

/**
 * Pointer capture while the calling screen (a stream, the controller test) is shown. Android 14 makes a DualSense's
 * touchpad a mouse: a cursor shows and a click lands where the cursor is. Captured, the cursor goes and the touchpad
 * sends the finger's absolute position (SOURCE_TOUCHPAD), which goes to the same handlers as MainActivity's motion
 * events, so a click's side is the finger's. Every other captured event is dropped. The window drops capture when it
 * loses focus: it is asked again when focus comes back. Without capture (refused, or no window focus) the pointer
 * works as before. Nothing else in the app captures, so the remote's pointer and the UI stay as they are elsewhere.
 */
@Composable
fun CapturePointer() {
    val view = LocalView.current
    DisposableEffect(view) {
        holders++
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { if (it) view.requestPointerCapture() }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        view.setOnCapturedPointerListener { _, event ->
            if (isCapturedTouchpad(event.source)) {
                ControllerTestInput.active?.onMotion?.invoke(event) == true || StreamInput.active?.onMotion(event) == true
            }
            true
        }
        if (view.hasWindowFocus()) view.requestPointerCapture()
        onDispose {
            view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            // Two screens can overlap in a transition: the last one to go releases it.
            if (--holders == 0) {
                view.setOnCapturedPointerListener(null)
                view.releasePointerCapture()
            }
        }
    }
}

private var holders = 0 // main thread only
