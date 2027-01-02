// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.store

import io.github.nosferatuzodd7.orbislinktv.remoteplay.Console
import io.github.nosferatuzodd7.orbislinktv.remoteplay.ConsoleState
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import java.net.SocketTimeoutException
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/**
 * Which package installer answers on [console] now, in its own form; null when none does. Only readings, with short limits;
 * nexHEN first, whose queue nothing else serves. Never a PS4's 9090, where a payload loader may listen. Blocking, for no
 * longer than one connection and one answer may take.
 */
internal fun answeringInstaller(
    console: Console,
    http: (PackageInstaller) -> ConsoleHttp = { ConsoleHttp(console.address, it.port, connectTimeoutMs = 1_200, readTimeoutMs = 2_000) },
): PackageInstaller? {
    // Whatever a hostile answer makes of it, it is no answer.
    fun failure(kind: PackageInstaller): Throwable? = runCatching { Installer.of(kind, http(kind)).check() }.exceptionOrNull()
    if (!console.isPs5) {
        val nexhen = failure(PackageInstaller.NexhenPs4) ?: return PackageInstaller.NexhenPs4
        // The same port: one that had no answer in time is not waited for again.
        return PackageInstaller.Rpi.takeIf { nexhen.cause !is SocketTimeoutException && failure(it) == null }
    }
    // Two ports, asked at the same time.
    val dpi = FutureTask { failure(PackageInstaller.EtahenDpi2) }
    thread(isDaemon = true, name = "dpi-probe") { dpi.run() }
    if (failure(PackageInstaller.NexhenPs5) == null) return PackageInstaller.NexhenPs5
    val page = dpi.get() ?: return PackageInstaller.EtahenDpi2
    return PackageInstaller.OnionhenPage.takeIf { (page as? StoreException)?.failure == StoreFailure.OnionhenSilent }
}

/** That no package installer answered the last probe, and how to turn on [unlock]'s; when it is not known which runs, each one's. */
fun silentInstaller(console: Console, unlock: Unlock.Hen): StoreFailure? = when {
    unlock.installer != null -> null
    unlock.name == "nexHEN" -> StoreFailure.NexhenSilent
    unlock.name == "OnionHEN" -> StoreFailure.OnionhenSilent
    console.isPs5 -> if (unlock.name == "etaHEN" && !unlock.maybeOnionhen) StoreFailure.DpiOff else StoreFailure.NoInstallerPs5
    else -> if (unlock.name == "GoldHEN") StoreFailure.RpiClosed else StoreFailure.NoInstallerPs4
}

/**
 * Whether the Store is shown for [console] at all: awake and unlocked by the last probe, whether its package installer
 * answers or not ([silentInstaller] says so on the page). No [unlock] (not probed yet, in standby, gone) counts as lost.
 */
fun storeOffered(console: Console, unlock: Unlock?): Boolean = console.state == ConsoleState.Ready && unlock is Unlock.Hen
