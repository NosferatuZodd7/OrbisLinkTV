// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.view.KeyEvent
import android.view.MotionEvent
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerManager
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ControllerState

/**
 * Gamepad input while a stream is in front: MainActivity offers every key and motion here before the UI. Only
 * gamepad sources reach the console ([ControllerManager] drops the rest); the TV remote, and Back from any device,
 * stay with the UI, where Back opens the stream menu. Options held, then Create, also opens it, for a controller alone
 * (Create first, then Options, is the touchpad click: [io.github.nosferatuzodd7.orbislinktv.remoteplay.input.TouchpadCombo]).
 */
class StreamInput(
    private val controllers: ControllerManager,
    send: (ControllerState) -> Unit,
    private val onMenu: () -> Unit,
) {
    init {
        controllers.onStateChanged = send
        send(controllers.state)
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
        if (!controllers.onKeyEvent(event)) return false
        if (controllers.state.buttons and MENU_CHORD == MENU_CHORD) {
            controllers.releaseAll() // the chord itself never reaches a game as a held Options + Share
            onMenu()
        }
        return true
    }

    fun onMotion(event: MotionEvent) = controllers.onMotionEvent(event)

    /** The stream left the front: nothing stays pressed on the console. */
    fun detach() {
        controllers.releaseAll()
        controllers.onStateChanged = null
    }

    companion object {
        const val MENU_CHORD = ControllerState.OPTIONS or ControllerState.SHARE

        /** Set while a stream is in front and its menu is closed; MainActivity reads it. Main thread only. */
        var active: StreamInput? = null
    }
}
