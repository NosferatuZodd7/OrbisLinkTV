// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.view.KeyEvent
import android.view.MotionEvent

/** The controller test screen's input: MainActivity offers every key and motion here first while it is set. */
class ControllerTestInput(val onKey: (KeyEvent) -> Boolean, val onMotion: (MotionEvent) -> Boolean) {
    companion object {
        /** Set while the controller test screen is open. Main thread only. */
        var active: ControllerTestInput? = null
    }
}
