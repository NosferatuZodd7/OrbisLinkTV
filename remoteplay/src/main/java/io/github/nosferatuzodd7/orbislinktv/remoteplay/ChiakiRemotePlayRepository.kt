// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import android.content.Context
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialStore
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnavailableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.CredentialsUnreadableException
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FirstAnsweringTransport
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpClient
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.GameIcon
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.PackageInstaller
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.Unlock
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.UnlockProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** The blocking native calls, behind an interface so the mapping below is testable on the JVM. */
internal interface DiscoveryNative {
    fun probe(address: String, timeoutMs: Int): Array<ByteArray?>

    fun scan(timeoutMs: Int): Array<ByteArray?>
}

/** Registration and wake-up natives, likewise. */
internal interface RegistrationNative {
    fun register(address: String, ps5: Boolean, systemVersion: String, accountId: ByteArray, pin: Int, timeoutMs: Int): ByteArray

    fun wakeup(address: String, registKey: ByteArray, ps5: Boolean): Int
}

private object ChiakiRegistrationNative : RegistrationNative {
    override fun register(address: String, ps5: Boolean, systemVersion: String, accountId: ByteArray, pin: Int, timeoutMs: Int) =
        ChiakiNative.register(address, ps5, systemVersion, accountId, pin, timeoutMs)

    override fun wakeup(address: String, registKey: ByteArray, ps5: Boolean) = ChiakiNative.wakeup(address, registKey, ps5)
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
class ChiakiRemotePlayRepository internal constructor(
    private val native: DiscoveryNative,
    private val registration: RegistrationNative,
    private val store: CredentialStore,
    private val answeringInstaller: (Console, mayBeNexhen: () -> Boolean) -> PackageInstaller? = { _, _ -> null },
) : RemotePlayRepository {
    /** [answeringInstaller]: which of a console's package installers answers now, as [UnlockProbe] asks it; blocking. */
    constructor(context: Context, answeringInstaller: (Console, mayBeNexhen: () -> Boolean) -> PackageInstaller?) :
        this(ChiakiDiscoveryNative, ChiakiRegistrationNative, CredentialStore.create(context.applicationContext), answeringInstaller)

    override suspend fun unlock(console: Console): Result<Unlock> =
        withContext(Dispatchers.IO) { runCatching { UnlockProbe(answeringInstaller).probe(console) } }

    override suspend fun gameIcon(console: Console, titleId: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        val ftp = FirstAnsweringTransport(
            UnlockProbe.ports(console).map { FtpClient(FtpClient.Config(host = console.address, port = it, connectTimeoutMs = 1_200, readTimeoutMs = 3_000)) },
        )
        GameIcon.fetch(ftp, titleId)?.let { Result.success(it) } ?: Result.failure(IOException("no icon for $titleId"))
    }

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

    override suspend fun registerConsole(console: Console, pin: String, accountId: String): Result<Registration> {
        val pinValue = parsePin(pin) ?: return Result.failure(RegistrationException.InvalidPin())
        val account = AccountId.parse(accountId).getOrElse { return Result.failure(it) }
        return registrationCall {
            // Check the store first: once the console has registered us, keys that cannot be saved are lost.
            store.all()
            val accountBytes = account.bytes()
            val blob = try {
                registration.register(console.address, console.isPs5, console.systemVersion, accountBytes, pinValue, REGIST_TIMEOUT_MS)
            } finally {
                accountBytes.fill(0)
            }
            val registered = RegistBlob.read(blob, account, console.address)
            try {
                store.save(registered)
                registered.toRegistration()
            } finally {
                registered.registKey.fill(0)
                registered.rpKey.fill(0)
            }
        }
    }

    override suspend fun registrations(): Result<List<Registration>> = registrationCall {
        store.all().map { it.toRegistration() }
    }

    override suspend fun forgetConsole(consoleId: String): Result<Unit> = registrationCall {
        store.all().filter { it.hostId.equals(consoleId, ignoreCase = true) }.map { it.hostId }.distinct().forEach(store::forget)
    }

    override suspend fun forgetAllRegistrations(): Result<Unit> = registrationCall { store.reset() }

    override suspend fun wakeConsole(console: Console): Result<Unit> = registrationCall {
        val registered = store.all().lastOrNull { it.hostId.equals(console.id, ignoreCase = true) }
            ?: throw RegistrationException.NotRegistered(console.id)
        val result = try {
            registration.wakeup(console.address, registered.registKey, registered.isPs5)
        } finally {
            registered.registKey.fill(0)
            registered.rpKey.fill(0)
        }
        // A bad hex key reads back as chiaki's invalid-data error; the number is all the UI needs.
        if (result != 0) throw RegistrationException.Unavailable(IOException("wake-up failed (chiaki error $result)"))
    }

    private suspend fun <T> registrationCall(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: RegistrationException) {
            Result.failure(e)
        } catch (e: CredentialsUnreadableException) {
            Result.failure(e) // typed for the UI: offer forgetAllRegistrations
        } catch (e: CredentialsUnavailableException) {
            Result.failure(e) // typed for the UI: offer retry, never reset
        } catch (e: IOException) {
            Result.failure(RegistrationException.Unavailable(e))
        } catch (e: LinkageError) {
            Result.failure(RegistrationException.Unavailable(e))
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
        // chiaki's own steps time out after 3 s each (regist.c); this only bounds the whole.
        const val REGIST_TIMEOUT_MS = 20000
    }
}
