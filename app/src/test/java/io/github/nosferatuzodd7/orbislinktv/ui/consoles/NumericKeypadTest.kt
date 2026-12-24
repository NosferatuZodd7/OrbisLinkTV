package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NumericKeypadTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val confirmed = mutableListOf<String>()

    private fun string(@StringRes id: Int) = rule.activity.getString(id)

    private fun show(maxLength: Int = 8) {
        confirmed.clear()
        val first = FocusRequester()
        rule.setContent {
            var value by remember { mutableStateOf("") }
            OrbisLinkTvTheme {
                NumericKeypad(value, { value = it }, { confirmed += value }, maxLength, first)
            }
            LaunchedEffect(Unit) { first.requestFocus() }
        }
        rule.onNode(isFocused()).assertTextEquals("1") // firstKeyFocus lands on "1"
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }

    /** Enters a digit 0–9 by moving the focus from "1" (top-left) to its key and pressing Center. */
    private fun tap(digit: Char) {
        gotoFirst()
        val n = digit - '0'
        val (row, col) = if (n == 0) 3 to 1 else (n - 1) / 3 to (n - 1) % 3
        repeat(row) { press(Key.DirectionDown) }
        repeat(col) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
    }

    private fun gotoFirst() {
        // Focus starts somewhere on the grid; climb to the top-left "1".
        repeat(3) { press(Key.DirectionUp) }
        repeat(3) { press(Key.DirectionLeft) }
    }

    private fun confirm() {
        gotoFirst()
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.DirectionCenter)
    }

    @Test
    fun theDpadEntersDigitsAndOkConfirms() {
        show()
        "123".forEach { tap(it) }
        confirm()
        assertEquals(listOf("123"), confirmed)
    }

    @Test
    fun backspaceRemovesTheLastDigit() {
        show()
        tap('1'); tap('2')
        gotoFirst()
        repeat(3) { press(Key.DirectionDown) } // to "⌫" (bottom-left)
        press(Key.DirectionCenter)
        confirm()
        assertEquals(listOf("1"), confirmed)
    }

    @Test
    fun itNeverExceedsTheMaxLength() {
        show(maxLength = 2)
        "123".forEach { tap(it) } // the third digit is refused
        confirm()
        assertEquals(listOf("12"), confirmed)
    }

    @Test
    fun aPhysicalKeyboardTypesDigitsAndEnterOnOkConfirms() {
        show()
        press(Key.Five)
        press(Key.NumPad7)
        // A remote whose OK sends Enter: on the OK key it confirms.
        gotoFirst()
        repeat(3) { press(Key.DirectionDown) }
        repeat(2) { press(Key.DirectionRight) }
        rule.onNode(isFocused()).assertTextEquals(string(R.string.keypad_ok))
        press(Key.Enter)
        assertEquals(listOf("57"), confirmed)
    }

    @Test
    fun enterOnADigitKeyTypesItRatherThanConfirming() {
        show() // focus starts on "1"
        press(Key.Enter) // a remote whose OK sends Enter, on the "1" key
        assertEquals(emptyList<String>(), confirmed) // not confirmed
        confirm()
        assertEquals(listOf("1"), confirmed) // the digit was entered instead
    }

    @Test
    fun aHeldEnterIsOnePress() {
        show() // focus starts on "1"
        fun enter(action: Int, repeat: Int) {
            rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(0, repeat * 50L, action, KeyEvent.KEYCODE_ENTER, repeat)) }
            rule.waitForIdle()
        }
        repeat(6) { enter(KeyEvent.ACTION_DOWN, it) } // held: the system repeats it, and the page follows
        enter(KeyEvent.ACTION_UP, 0)
        confirm()
        assertEquals(listOf("1"), confirmed)
    }

    @Test
    fun enterActsOnWhatIsTypedNow() {
        show() // focus starts on "1"
        repeat(3) { press(Key.Enter) } // with the focus still there
        repeat(3) { press(Key.DirectionDown) } // to "⌫"
        press(Key.Enter); press(Key.Enter)
        repeat(2) { press(Key.DirectionRight) }
        press(Key.Seven) // typed with the focus on OK
        press(Key.Enter)
        assertEquals(listOf("17"), confirmed)
    }
}
