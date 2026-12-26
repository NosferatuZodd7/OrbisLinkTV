// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.remoteplay

import io.github.nosferatuzodd7.orbislinktv.remoteplay.credentials.RegisteredConsole

/** A console this TV is registered on, as the UI sees it: no keys. */
data class Registration(
    /** host-id, as [Console.id]. */
    val consoleId: String,
    val nickname: String,
    /** The account ID in base64, as stored. */
    val accountId: String,
    val isPs5: Boolean,
)

/** Why the console refused a registration (chiaki `CHIAKI_RP_APPLICATION_REASON_*`). */
enum class RejectReason { WrongPin, AccountNotRecognised, InUse, ConsoleCrashed, VersionMismatch, NotReady, Other }

/**
 * Why registration or wake-up failed; the message is fit to show the user. Store failures come as the store's own
 * types instead (see [RemotePlayRepository.registerConsole]).
 */
sealed class RegistrationException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidPin : RegistrationException("The PIN is the 8 digits the console shows under Remote Play > Link Device.")

    /** [openPsid] marks the one case the UI localizes specially: a 32-hex OpenPSID typed instead of the account ID. */
    class InvalidAccountId(message: String, val openPsid: Boolean = false) : RegistrationException(message)

    class Rejected(val reason: RejectReason) : RegistrationException(rejectMessage(reason))

    class NoAnswer(val address: String) :
        RegistrationException("The console at $address did not answer. Is it on and on the same network?")

    class NotRegistered(val consoleId: String) : RegistrationException("This TV is not registered on that console yet.")

    class Unavailable(cause: Throwable) : RegistrationException("Remote Play could not start: ${cause.message}", cause)
}

// OrbisLink's explainRefusal (stream/registration.cpp).
private fun rejectMessage(reason: RejectReason) = when (reason) {
    RejectReason.WrongPin -> "The console rejected the PIN. Ask for a new one on the console (it is only valid " +
        "for a few minutes) and type it again."
    RejectReason.AccountNotRecognised -> "The console did not recognise the account ID. It must belong to the PSN " +
        "account signed in on the console when the PIN was requested (each user has their own), not the user name."
    RejectReason.InUse -> "The console's Remote Play is in use by another device. Close that session and try again."
    RejectReason.ConsoleCrashed -> "The console's Remote Play crashed. Restart the console and try again."
    RejectReason.VersionMismatch -> "The console did not accept the Remote Play version. Update the console and try again."
    RejectReason.NotReady -> "The console is not ready to register a device. Check that Remote Play is turned on in its " +
        "settings and that the user of this account is signed in on it."
    RejectReason.Other -> "The console rejected the registration. Check the PIN (valid for a few minutes), the " +
        "PSN account ID, and that the console is on the same network."
}

internal fun rejectReason(code: Int): RejectReason = when (code.toLong() and 0xffffffffL) {
    0x80108b09L -> RejectReason.WrongPin
    0x80108b02L -> RejectReason.AccountNotRecognised
    0x80108b10L -> RejectReason.InUse
    0x80108b15L -> RejectReason.ConsoleCrashed
    0x80108b11L -> RejectReason.VersionMismatch
    0x80108b03L, 0x80108b12L -> RejectReason.NotReady
    else -> RejectReason.Other
}

/** 8 digits, spaces allowed (the console shows "1234 5678"). */
internal fun parsePin(text: String): Int? = text.filterNot { it.isWhitespace() }.takeIf { it.length == 8 && it.all { c -> c in '0'..'9' } }?.toInt()

internal fun RegisteredConsole.toRegistration() = Registration(hostId, nickname, accountId, isPs5)

// Layout of ChiakiNative.register's result (chiaki-jni.c, REGIST_BLOB_SIZE), big-endian.
internal object RegistBlob {
    const val OK = 0
    const val REJECTED = 1
    const val TIMEOUT = 2
    const val START_FAILED = 3
    const val SIZE = 4 + 4 + 4 + 4 + 6 + 0x20 + 16 + 16

    /**
     * The registration [blob] holds, for [accountId]; or the typed failure, thrown. Wipes [blob] either way: the keys
     * leave it only as the [RegisteredConsole]'s own arrays.
     */
    fun read(blob: ByteArray, accountId: AccountId, address: String): RegisteredConsole {
        try {
            require(blob.size == SIZE) { "registration result has ${blob.size} bytes" }
            val buffer = java.nio.ByteBuffer.wrap(blob)
            val outcome = buffer.int
            val detail = buffer.int
            when (outcome) {
                OK -> Unit
                REJECTED -> throw RegistrationException.Rejected(rejectReason(detail))
                TIMEOUT -> throw RegistrationException.NoAnswer(address)
                START_FAILED -> throw RegistrationException.Unavailable(java.io.IOException("chiaki error $detail"))
                else -> throw RegistrationException.Unavailable(java.io.IOException("registration ended with $outcome"))
            }
            val target = buffer.int
            val rpKeyType = buffer.int
            val mac = ByteArray(6).also(buffer::get)
            val nickname = ByteArray(0x20).also(buffer::get)
            val registKey = ByteArray(16).also(buffer::get)
            val rpKey = ByteArray(16).also(buffer::get)
            return RegisteredConsole(
                hostId = mac.joinToString("") { "%02X".format(it) },
                nickname = nickname.copyOf(nickname.indexOf(0).let { if (it < 0) nickname.size else it }).toString(Charsets.UTF_8),
                accountId = accountId.base64,
                isPs5 = target >= PS5_TARGET_MIN,
                target = target,
                registKey = registKey,
                rpKey = rpKey,
                rpKeyType = rpKeyType,
            )
        } finally {
            blob.fill(0)
        }
    }

    // chiaki ChiakiTarget: PS5 targets start at CHIAKI_TARGET_PS5_UNKNOWN (1000000).
    private const val PS5_TARGET_MIN = 1000000
}
