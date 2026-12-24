// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpEntry
import io.github.nosferatuzodd7.orbislinktv.remoteplay.payloads.FtpException
import java.io.File
import java.text.Collator
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * A console's trophies, read over its FTP and only read (docs/design.md, "Trophy Vault"). Blocking: call it off the
 * main thread. [cacheDir] is where the PS4's trophy_local.db is copied for the read and deleted after it. [ps5Enabled]
 * is the app's BuildConfig.PS5_TROPHIES_ENABLED: the PS5 reader is in test builds only.
 */
class TrophyVault(
    private val ftp: TrophyFtp,
    private val cacheDir: File,
    private val isPs5: Boolean,
    private val ps5Enabled: Boolean,
    private val language: String = "en-US",
) {
    /**
     * Every user's trophies. Never throws: a console that stops answering is [TrophyRead.ConsoleLost]. [onStep] hears
     * what is read next, on the calling thread; it may throw to stop the read there (a cancelled coroutine).
     */
    fun read(onStep: (TrophyStep) -> Unit = {}): TrophyRead {
        if (isPs5 && !ps5Enabled) return TrophyRead.NotSupported(Unsupported.PS5_NOT_IN_THIS_BUILD)
        // One read at a time, also when the vault is left and opened again: the first one stops at its next step. Two at
        // once would crowd the console's FTP, and the PS4 reader's clean-up would take the other's copy.
        return asUsers { if (isPs5) Ps5Trophies(ftp, language).read(onStep) else Ps4Trophies(ftp, cacheDir).read(onStep) }
    }

    /**
     * What [before], this vault's own read, could not read, asked again: a PS5's games one by one, a PS4 user's one list.
     * The same users in the same order, with every game already read as it was. Otherwise as [read].
     */
    fun readAgain(before: TrophyRead.Users, onStep: (TrophyStep) -> Unit = {}): TrophyRead = asUsers {
        val ps5 = Ps5Trophies(ftp, language)
        val ps4 = Ps4Trophies(ftp, cacheDir)
        before.users.mapIndexed { i, user ->
            val step = TrophyStep(i + 1, before.users.size)
            if (user.skipped == 0) return@mapIndexed user
            onStep(step)
            if (isPs5) ps5.readAgain(user) { game, games -> onStep(step.copy(game = game, games = games)) } else ps4.readAgain(user)
        }
    }

    private fun asUsers(read: () -> List<UserTrophies>): TrophyRead = try {
        TrophyRead.Users(oneRead.withLock(read))
    } catch (e: FtpException) {
        // The readers handle the server's "no" file by file; what reaches here is /user/home not listed, or the console gone.
        if (e.final) TrophyRead.Unread else TrophyRead.ConsoleLost
    }

    companion object {
        /** Held by whoever reads trophies or their pictures; the card's check gives way to it. */
        internal val oneRead = ReentrantLock()

        /**
         * Whether a console's card offers "Trophies". [payloadsFtpAnswers] is the signal the Payloads page already has
         * (the console's FTP server answered); without it the answer is no and nothing is sent. NOVA is not an input: it
         * cannot read trophies, so NOVA alone never offers them. With it, one more question over that same server (no
         * new port): on a PS4, whether a user has a trophy_local.db; on a PS5 (test builds only), whether
         * /user/trophy2/nobackup/conf holds a set. Never throws: a console that stops answering is "no". Null, with nothing
         * sent, while a vault is being read: it cannot tell now.
         */
        fun trophiesReadable(ftp: TrophyFtp, isPs5: Boolean, ps5Enabled: Boolean, payloadsFtpAnswers: Boolean): Boolean? {
            if (!payloadsFtpAnswers || (isPs5 && !ps5Enabled)) return false
            if (!oneRead.tryLock()) return null
            return try {
                if (isPs5) ftp.list(PS5_CONF).any { it.isDirectory && TrophyImages.SET_ID.matches(it.name) }
                else users(ftp).any { u -> listOrNull(ftp, "/user/home/$u/trophy/db")?.any { !it.isDirectory && it.name == "trophy_local.db" } == true }
            } catch (e: FtpException) {
                false
            } finally {
                oneRead.unlock()
            }
        }

        internal const val PS5_CONF = "/user/trophy2/nobackup/conf"
        private val USER_FOLDER = Regex("[0-9a-fA-F]{8}")

        /** The console's user folders under /user/home (8 hex digits, as the PC app takes them). */
        internal fun users(ftp: TrophyFtp): List<String> =
            ftp.list("/user/home").filter { it.isDirectory && USER_FOLDER.matches(it.name) }.map { it.name }

        /** A user with the name in their username.dat (NUL-padded, at most 64 bytes); "" when it does not read as one. */
        internal fun user(ftp: TrophyFtp, folder: String): TrophyUser {
            val bytes = readOrNull(ftp) { it.read("/user/home/$folder/username.dat", 64) } ?: return TrophyUser(folder, "")
            val end = bytes.indexOf(0).let { if (it < 0) bytes.size else it }
            val name = bytes.copyOf(end)
            return TrophyUser(folder, if (name.any { (it.toInt() and 0xff) < 0x20 }) "" else String(name, Charsets.UTF_8).trim())
        }

        /** [list] of [dir], or null when the server says it is not there; a console gone still throws. */
        internal fun listOrNull(ftp: TrophyFtp, dir: String): List<FtpEntry>? = readOrNull(ftp) { it.list(dir) }

        internal fun <T> readOrNull(ftp: TrophyFtp, op: (TrophyFtp) -> T): T? =
            try { op(ftp) } catch (e: FtpException) { if (e.final) null else throw e }

        internal fun byName(): Comparator<TrophyGame> = compareBy(Collator.getInstance()) { it.name }
    }
}
