// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** The blocking native calls, behind an interface so the mapping below is testable on the JVM. */
internal interface DiscoveryNative {
    fun probe(address: String, timeoutMs: Int): Array<ByteArray?>

    fun scan(timeoutMs: Int): Array<ByteArray?>
}

private object ChiakiDiscoveryNative : DiscoveryNative {
    override fun probe(address: String, timeoutMs: Int) = ChiakiNative.discoveryProbe(address, timeoutMs, 0)

    override fun scan(timeoutMs: Int): Array<ByteArray?> {
        val targets = lanTargets(localIpv4Addresses())
        return ChiakiNative.discoveryScan(targets.broadcasts.toTypedArray(), targets.hosts.toTypedArray(), timeoutMs)
    }
}

/**
 * [RemotePlayRepository] on chiaki-lib. Discovery needs no lock or Wi-Fi API: the consoles answer with unicast
 * UDP to our socket, which Wi-Fi multicast filtering does not drop, and the same code serves Ethernet.
 */
class ChiakiRemotePlayRepository internal constructor(private val native: DiscoveryNative) : RemotePlayRepository {
    // The context is part of the contract :app wires; registration (decision D9) will need it for storage.
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this(ChiakiDiscoveryNative)

    override suspend fun discoverConsoles(): Result<List<Console>> = call {
        consolesFrom(native.scan(SCAN_TIMEOUT_MS))
    }

    override suspend fun addConsole(address: String): Result<Console> {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return Result.failure(DiscoveryException.InvalidAddress(address))
        return call {
            val fields = try {
                native.probe(trimmed, PROBE_TIMEOUT_MS)
            } catch (e: IllegalArgumentException) {
                throw DiscoveryException.InvalidAddress(trimmed)
            }
            val console = consolesFrom(fields).firstOrNull() ?: throw DiscoveryException.NoAnswer(trimmed, PROBE_TIMEOUT_MS)
            if (console.address.isEmpty()) console.copy(address = trimmed) else console
        }
    }

    private suspend fun <T> call(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: DiscoveryException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(DiscoveryException.Unavailable(e))
        } catch (e: LinkageError) {
            // libchiakijni.so missing for this ABI or failed to load.
            Result.failure(DiscoveryException.Unavailable(e))
        }
    }

    private companion object {
        // OrbisLink's values, validated against a real PS5.
        const val PROBE_TIMEOUT_MS = 2000
        const val SCAN_TIMEOUT_MS = 3000
    }
}
