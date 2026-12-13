// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.updates

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.updater.Channel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UpdateChannelStoreTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("updates", Context.MODE_PRIVATE)

    @Test
    fun nothingSavedFollowsTheBuild() {
        assertEquals(Channel.STABLE, UpdateChannelStore(prefs, "0.1.1").load())
        assertEquals(Channel.BETA, UpdateChannelStore(prefs, "0.1.1-dev.3").load()) // installed from a pre-release
    }

    @Test
    fun aSavedChoiceStays() {
        UpdateChannelStore(prefs, "0.1.1-dev.3").save(Channel.STABLE)
        assertEquals(Channel.STABLE, UpdateChannelStore(prefs, "0.1.1-dev.3").load())
        UpdateChannelStore(prefs, "0.1.1").save(Channel.BETA)
        assertEquals(Channel.BETA, UpdateChannelStore(prefs, "0.1.1").load())
    }
}
