// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Regression: "Transferir e instalar" replaced its button with "A transferir…", focus fell to the Settings tab, and
// focusing a tab opened it, closing Updates mid-download. The same closed "Receber do PC" while it opened.
class TabFocusTest {
    @Test
    fun focusingTheOwnTabKeepsASubScreen() {
        assertFalse(tabFocusNavigates("settings/updates", "settings"))
        assertFalse(tabFocusNavigates("consoles/receive", "consoles"))
        assertFalse(tabFocusNavigates("consoles/payloads", "consoles"))
        assertFalse(tabFocusNavigates("about/license", "about"))
        assertFalse(tabFocusNavigates("settings", "settings"))
    }

    @Test
    fun focusingAnotherTabStillOpensIt() {
        assertTrue(tabFocusNavigates("settings/updates", "consoles"))
        assertTrue(tabFocusNavigates("consoles/receive", "settings"))
        assertTrue(tabFocusNavigates("consoles", "about"))
    }
}
