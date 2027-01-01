// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.nosferatuzodd7.orbislinktv.R
import org.junit.Assert.assertFalse
import org.robolectric.Shadows

/** The labels the billboard's primary slot can have: where the app puts the focus when it starts. */
internal val PrimaryLabels = listOf(R.string.hero_play, R.string.hero_wake_and_play, R.string.hero_register, R.string.consoles_add_by_address)

internal fun AndroidComposeTestRule<*, out ComponentActivity>.focusedLabel() =
    onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()

/** Waits for the launch focus on the billboard's primary slot, then goes Up to the top bar (onto Consoles). */
@OptIn(ExperimentalTestApi::class)
internal fun AndroidComposeTestRule<*, out ComponentActivity>.upToTopBar() {
    val labels = PrimaryLabels.map { activity.getString(it) }
    waitUntil(5_000) { focusedLabel() in labels }
    onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
    waitForIdle()
}

internal fun AndroidComposeTestRule<*, out ComponentActivity>.softInputVisible(): Boolean {
    waitForIdle()
    return Shadows.shadowOf(activity.getSystemService(InputMethodManager::class.java)).isSoftInputVisible
}

/** Back while the system keyboard is up: the keyboard takes it, the app hears nothing. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.hideSoftInput() {
    runOnUiThread { activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(activity.window.decorView.windowToken, 0) }
    assertFalse(softInputVisible())
}
