// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock

/**
 * Which package installer answers on [console] now, in its own form; null when none does. Only readings, with short limits;
 * nexHEN first, whose queue nothing else serves. Never a PS4's 9090, where a payload loader may listen. Blocking.
 */
internal fun answeringInstaller(
    console: Console,
    http: (PackageInstaller) -> ConsoleHttp = { ConsoleHttp(console.address, it.port, connectTimeoutMs = 1_200, readTimeoutMs = 2_000) },
): PackageInstaller? {
    val kinds = if (console.isPs5) listOf(PackageInstaller.NexhenPs5, PackageInstaller.EtahenDpi2) else listOf(PackageInstaller.NexhenPs4, PackageInstaller.Rpi)
    return kinds.firstOrNull {
        try {
            Installer.of(it, http(it)).check()
            true
        } catch (_: StoreException) {
            false
        }
    }
}

/** That no package installer answered the last probe, and how to turn on [unlock]'s; when it is not known which runs, each one's. */
fun silentInstaller(console: Console, unlock: Unlock.Hen): StoreFailure? = when {
    unlock.installer != null -> null
    unlock.name == "nexHEN" -> StoreFailure.NexhenSilent
    console.isPs5 -> if (unlock.name == "etaHEN") StoreFailure.DpiOff else StoreFailure.NoInstallerPs5
    else -> if (unlock.name == "GoldHEN") StoreFailure.RpiClosed else StoreFailure.NoInstallerPs4
}

/**
 * Whether the Store is shown for [console] at all: awake and unlocked by the last probe, whether its package installer
 * answers or not ([silentInstaller] says so on the page). No [unlock] (not probed yet, in standby, gone) counts as lost.
 */
fun storeOffered(console: Console, unlock: Unlock?): Boolean = console.state == ConsoleState.Ready && unlock is Unlock.Hen
