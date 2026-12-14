// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import androidx.core.content.edit
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.ButtonLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.GamepadInfo
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.InputNormalizer
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.calibratedLayout
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.resolveLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * How Sony pads' buttons are read: the user's [LayoutChoice] and, for Auto, each pad's calibration (two presses, Cross
 * then Circle). Kept in the app's private SharedPreferences by device descriptor, never logged. Main thread only.
 */
class PadLayouts(private val prefs: SharedPreferences) {
    /** What the UI shows; every change makes a new value, so reading it recomposes. */
    data class State(
        val choice: LayoutChoice,
        /** The device and key of the first press (Cross) of a calibration in progress. */
        val first: Pair<Int, Int>? = null,
        /** The last two presses matched no layout; the user starts again. */
        val notRecognised: Boolean = false,
        val revision: Int = 0,
    )

    private val _state = MutableStateFlow(State(loadChoice()))
    val state: StateFlow<State> = _state.asStateFlow()

    /** Called after the layouts changed (ControllerManager.layoutsChanged). */
    var onChanged: () -> Unit = {}

    // Keys of a pad being calibrated whose release must not reach the screens (the press never did).
    private val heldDuringCalibration = mutableSetOf<Pair<Int, Int>>()

    fun layoutOf(pad: GamepadInfo): ButtonLayout = resolveLayout(pad, state.value.choice, calibrated(pad.descriptor))

    fun needsCalibration(pad: GamepadInfo) = pad.isSony && state.value.choice == LayoutChoice.Auto && calibrated(pad.descriptor) == null

    /** Automatic forgets every calibration, so each pad is asked again at its next press. */
    fun setChoice(choice: LayoutChoice) {
        prefs.edit {
            if (choice == LayoutChoice.Auto) prefs.all.keys.filter { it.startsWith(CALIBRATED) }.forEach { remove(it) }
            putString(CHOICE, choice.name)
        }
        _state.update { State(choice, revision = it.revision + 1) }
        onChanged()
    }

    /**
     * A key from [pads] while one of them waits for its calibration: that pad's buttons are taken here (D-pad keys
     * still move the focus), everything else is left alone. Returns true when the key was taken.
     */
    fun onKey(event: KeyEvent, pads: List<GamepadInfo>): Boolean {
        val key = event.deviceId to event.keyCode
        if (event.action == KeyEvent.ACTION_UP && heldDuringCalibration.remove(key)) return true
        if (!InputNormalizer.isGamepadSource(event.source) || !KeyEvent.isGamepadButton(event.keyCode)) return false
        val pad = pads.firstOrNull { it.id == event.deviceId }?.takeIf(::needsCalibration) ?: return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        heldDuringCalibration += key
        if (event.repeatCount > 0) return true
        val first = state.value.first?.takeIf { it.first == pad.id }
        if (first == null) {
            _state.update { it.copy(first = key) }
            return true
        }
        val layout = calibratedLayout(first.second, event.keyCode)
        if (layout == null) {
            _state.update { it.copy(first = null, notRecognised = true) }
        } else {
            prefs.edit { putString(CALIBRATED + pad.descriptor, layout.name) }
            _state.update { State(it.choice, revision = it.revision + 1) }
            onChanged()
        }
        return true
    }

    private fun calibrated(descriptor: String): ButtonLayout? =
        prefs.getString(CALIBRATED + descriptor, null)?.let { name -> ButtonLayout.entries.firstOrNull { it.name == name } }

    // Never chosen: Android (Cross = A), the AOSP Sony layout. A stored choice, Automatic included, is kept as it is.
    private fun loadChoice() = prefs.getString(CHOICE, null)?.let { name -> LayoutChoice.entries.firstOrNull { it.name == name } } ?: LayoutChoice.Android

    companion object {
        private const val CHOICE = "choice"
        private const val CALIBRATED = "calibrated:"

        fun create(context: Context) = PadLayouts(context.getSharedPreferences("pad_layouts", Context.MODE_PRIVATE))
    }
}
