// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction.CheckAgain
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction.Connect
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction.InstallNewest
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction.Pair
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction.Reconnect
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelAction.Update
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState.Connected
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState.Failed
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState.NoAnswer
import io.github.nosferatuzodd7.orbislinktv.novasetup.NovaPanelState.NotConnected
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same table as OrbisLink's (`what_the_nova_panel_shows_and_offers`): both apps say and offer the same. */
class NovaPanelTest {
    private fun NovaPanelFacts.show(state: NovaPanelState, action: NovaPanelAction, orReconnect: Boolean = false, restartFirst: Boolean = false, upToDev2: Boolean = false) =
        assertEquals("$this", NovaPanelView(state, action, orReconnect, restartFirst, upToDev2), novaPanelView(this))

    @Test
    fun withNoNovaAndNoPairingItConnects() {
        NovaPanelFacts().show(NotConnected, Connect)
        NovaPanelFacts(kept = "v0.1.0-dev.3").show(NotConnected, Connect)
        NovaPanelFacts(failed = true).show(Failed, Connect)
        NovaPanelFacts(failed = true, busy = true).show(NovaPanelState.Working, NovaPanelAction.None)
    }

    @Test
    fun oneThatRunsIsPairedWithOrUpdatedAfterARestartAndNeverDoubled() {
        val runs = NovaPanelFacts(answers = true, runningBase = "0.1.0", running = "0.1.0-dev.3", newest = "v0.1.0-dev.4")
        runs.show(NotConnected, Pair)
        val paired = runs.copy(paired = true)
        paired.show(NotConnected, CheckAgain)
        paired.copy(failed = true).show(Failed, Update, restartFirst = true)
        paired.copy(failed = true, refused = true).show(Failed, Pair) // the console forgot this TV
        val on = paired.copy(session = true)
        on.copy(needsPermission = true).show(Connected, Pair)
        on.show(Connected, Update, restartFirst = true)
        on.copy(kept = "v0.1.0-dev.3").show(Connected, Update, restartFirst = true)
        // The same, a newer one than the published, a local build, or no answer from GitHub yet: no update.
        for (running in listOf("0.1.0-dev.4", "0.1.0-dev.5", "0.1.0", "0.1.0-local")) on.copy(running = running).show(Connected, CheckAgain)
        on.copy(newest = null).show(Connected, CheckAgain)
    }

    @Test
    fun oneThatIsFullIsOnlyCheckedAgain() {
        NovaPanelFacts(full = true).show(NotConnected, CheckAgain)
        val paired = NovaPanelFacts(full = true, paired = true, kept = "v0.1.0-dev.3", newest = "v0.1.0-dev.4")
        paired.show(NotConnected, CheckAgain)
        paired.copy(needsPermission = true).show(NotConnected, CheckAgain)
    }

    // Nobody knows whether one runs: what sends one is not offered.
    @Test
    fun whatDoesNotSayIsOnlyCheckedAgain() {
        NovaPanelFacts(unsure = true, failed = true).show(Failed, CheckAgain)
        NovaPanelFacts(unsure = true, failed = true, paired = true, kept = "v0.1.0-dev.3", newest = "v0.1.0-dev.4").show(Failed, CheckAgain)
    }

    @Test
    fun oneThatDoesNotSayItsVersionIsNotCalledOlder() {
        val on = NovaPanelFacts(answers = true, paired = true, session = true, runningBase = "0.1.0")
        on.show(Connected, CheckAgain, upToDev2 = true)
        on.copy(newest = "v0.1.0-dev.2").show(Connected, CheckAgain, upToDev2 = true)
        on.copy(newest = "v0.1.0-dev.3").show(Connected, InstallNewest, restartFirst = true, upToDev2 = true)
        on.copy(runningBase = "0.2.0", newest = "v0.1.0-dev.3").show(Connected, CheckAgain)
        on.copy(runningBase = "0.2.0", newest = "v0.3.0-dev.1").show(Connected, InstallNewest, restartFirst = true)
    }

    @Test
    fun pairedAndSilentItSendsTheKeptFileOrANewerOne() {
        val silent = NovaPanelFacts(paired = true, newest = "v0.1.0-dev.4")
        silent.show(NoAnswer, Connect)
        silent.copy(kept = "v0.1.0-dev.4").show(NoAnswer, Reconnect)
        silent.copy(kept = "v0.1.0-dev.3").show(NoAnswer, Update, orReconnect = true)
        val kept = silent.copy(kept = "v0.1.0-dev.3", newest = null)
        kept.show(NoAnswer, Reconnect)
        kept.copy(needsPermission = true).show(NoAnswer, Connect, orReconnect = true)
        kept.copy(failed = true).show(Failed, Reconnect)
    }
}
