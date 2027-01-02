// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.novasetup

import io.github.nosferatuzodd7.orbislinktv.nova.NovaVersion

// The NOVA panel without its look: the state it shows and the one thing it offers next, by the same table as
// OrbisLink's nova_panel.cpp. Everything here is already known to the app; nothing is asked of the console.

enum class NovaPanelState {
    /** No NOVA answers, or one does that this TV is not paired with, or not logged in to. */
    NotConnected,

    /** Paired, and no NOVA answers: off, restarting, or not loaded since. */
    NoAnswer,
    Working,
    Connected,

    /** Connecting or logging in ended in an error. */
    Failed,
}

enum class NovaPanelAction {
    /** While it works. */
    None,

    /** Send the newest NOVA and pair. */
    Connect,

    /** With the NOVA that runs, by the code on the console's screen. */
    Pair,

    /** Send the file kept on this TV again. */
    Reconnect,

    /** A newer one is known for certain. */
    Update,

    /** The one that runs does not say its version: no claim that it is older. */
    InstallNewest,
    CheckAgain,
}

data class NovaPanelFacts(
    val answers: Boolean = false,
    val paired: Boolean = false,
    val session: Boolean = false,
    val busy: Boolean = false,
    /** The last connection or login; false again once one works. */
    val failed: Boolean = false,
    /** And so because the console no longer knows this TV. */
    val refused: Boolean = false,
    /** One is there and has no connection left for this TV: nothing is sent beside it. */
    val full: Boolean = false,
    /** Something is there that did not say it is a NOVA this app knows, nor let this TV in: nothing is sent beside it either. */
    val unsure: Boolean = false,
    /** The notices are on and this TV's pairing lacks their permission: only pairing again gets it, or Connect. */
    val needsPermission: Boolean = false,
    /** The hello's bridge_release; null when it does not say. */
    val running: String? = null,
    /** The hello's bridge_version. */
    val runningBase: String? = null,
    /** The tag of the file kept on this TV. */
    val kept: String? = null,
    /** The tag of NOVA-HEN's newest release; null while not known. */
    val newest: String? = null,
)

data class NovaPanelView(
    val state: NovaPanelState = NovaPanelState.NotConnected,
    val action: NovaPanelAction = NovaPanelAction.Connect,
    /** Beside Update or Connect: the file kept here goes on working, for who does not want the newest one or cannot get it. */
    val orReconnect: Boolean = false,
    /** A NOVA that runs is never replaced by a second one: the console is restarted, and its jailbreak run, before [action]. */
    val restartFirst: Boolean = false,
    /** The NOVA that runs says no release and is 0.1.0: "dev.2 or earlier". */
    val upToDev2: Boolean = false,
)

fun novaPanelView(facts: NovaPanelFacts): NovaPanelView {
    val upToDev2 = facts.answers && facts.running == null && facts.runningBase == "0.1.0"
    if (facts.busy) return NovaPanelView(NovaPanelState.Working, NovaPanelAction.None, upToDev2 = upToDev2)
    var state = NovaPanelState.NotConnected
    val action = when {
        facts.full || facts.unsure -> NovaPanelAction.CheckAgain
        facts.answers && (!facts.paired || (facts.failed && facts.refused)) -> NovaPanelAction.Pair
        facts.answers && !facts.session && !facts.failed -> NovaPanelAction.CheckAgain
        facts.answers -> {
            state = NovaPanelState.Connected
            when {
                facts.needsPermission -> NovaPanelAction.Pair
                older(facts.running, facts.newest) -> NovaPanelAction.Update
                // Every release after dev.2 says which one it is, so with none newer than dev.2 there is nothing else to install.
                facts.running == null && older(if (upToDev2) "0.1.0-dev.2" else facts.runningBase, facts.newest) -> NovaPanelAction.InstallNewest
                else -> NovaPanelAction.CheckAgain
            }
        }
        facts.paired -> {
            state = NovaPanelState.NoAnswer
            when {
                facts.kept == null || facts.needsPermission -> NovaPanelAction.Connect
                // The way of Connect, with the newest file: Reconnect would send the old one again.
                older(facts.kept, facts.newest) -> NovaPanelAction.Update
                else -> NovaPanelAction.Reconnect
            }
        }
        else -> NovaPanelAction.Connect
    }
    return NovaPanelView(
        state = if (facts.failed && !facts.session) NovaPanelState.Failed else state,
        action = action,
        orReconnect = !facts.answers && !facts.full && !facts.unsure && facts.paired && facts.kept != null && action != NovaPanelAction.Reconnect,
        restartFirst = facts.answers && (action == NovaPanelAction.Update || action == NovaPanelAction.InstallNewest),
        upToDev2 = upToDev2,
    )
}

/** Whether [release] ("0.1.0-dev.3", or with its tag's "v") is older than the [newest]: false unless certain. */
private fun older(release: String?, newest: String?): Boolean {
    val one = NovaVersion.parse(release.orEmpty().removePrefix("v")) ?: return false
    val other = NovaVersion.parse(newest.orEmpty().removePrefix("v")) ?: return false
    return one < other
}
