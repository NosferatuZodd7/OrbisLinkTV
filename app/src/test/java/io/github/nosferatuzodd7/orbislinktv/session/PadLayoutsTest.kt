// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.session

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.remoteplay.input.LayoutChoice
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The PlayStation-buttons choice: Android when never chosen, a stored choice kept as it is (no migration). */
@RunWith(RobolectricTestRunner::class)
class PadLayoutsTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("pad_layouts_test", Context.MODE_PRIVATE)

    @Test
    fun aFreshStoreDefaultsToAndroid() {
        assertEquals(LayoutChoice.Android, PadLayouts(prefs).state.value.choice)
    }

    @Test
    fun aStoredAutomaticIsKept() {
        PadLayouts(prefs).setChoice(LayoutChoice.Auto)
        assertEquals(LayoutChoice.Auto, PadLayouts(prefs).state.value.choice)
        assertEquals("Auto", prefs.getString("choice", null))
    }
}
