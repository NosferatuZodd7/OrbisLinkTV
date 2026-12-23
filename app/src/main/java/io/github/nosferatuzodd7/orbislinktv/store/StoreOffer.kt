// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock

/** The package installers the Store speaks to, with the port each listens on (OrbisLink's docs/PROVIDERS.md). */
enum class PackageInstaller(val port: Int) {
    /** flatz's Remote Package Installer, beside GoldHEN on a PS4: takes addresses only, and can uninstall. */
    Rpi(12800),
    NexhenPs4(12800),
    NexhenPs5(9090),

    /** etaHEN's Direct Package Installer v2, off until the user turns it on (`DPI_v2=1`). */
    EtahenDpi2(12800),
}

/**
 * The installer an unlocked console has, from the probe's answer alone: never by trying ports. Null when that does not
 * tell (folders of several enablers, one this app has no name for): its packages are then shown without installing.
 */
fun packageInstaller(console: Console, unlock: Unlock.Hen): PackageInstaller? = when {
    unlock.several -> null
    // etaHEN's FTP server; with nexHEN's folder and not its own, that is not certain either.
    console.isPs5 && unlock.port == 1337 -> PackageInstaller.EtahenDpi2.takeIf { unlock.name != "nexHEN" }
    console.isPs5 -> PackageInstaller.NexhenPs5.takeIf { unlock.name == "nexHEN" }
    unlock.name == "GoldHEN" -> PackageInstaller.Rpi
    unlock.name == "nexHEN" -> PackageInstaller.NexhenPs4
    else -> null
}

/**
 * Whether the Store is shown for [console] at all: awake, unlocked by the last probe, and with something it can do
 * there. On a PS5 that is always so (app folders go over the FTP server that answered); a PS4 only takes packages. No
 * [unlock] (not probed yet, in standby, gone) counts as lost.
 */
fun storeOffered(console: Console, unlock: Unlock?): Boolean =
    console.state == ConsoleState.Ready && unlock is Unlock.Hen && (console.isPs5 || packageInstaller(console, unlock) != null)
