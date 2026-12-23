// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.trophies

/** A trophy's grade. PS4 `grade`: 1 platinum, 2 gold, 3 silver, anything else bronze (as the PC app reads it). */
enum class Grade { PLATINUM, GOLD, SILVER, BRONZE }

/** How many of a grade the user has, of how many the game has. */
data class GradeCount(val earned: Int, val total: Int)

/** One trophy of a game, as the console lists it for one user. [earnedAtMs]: Unix time in ms, when known. */
data class Trophy(
    val id: Int,
    val group: Int,
    val name: String,
    val detail: String,
    val grade: Grade,
    val hidden: Boolean,
    val earned: Boolean,
    val earnedAtMs: Long?,
)

/**
 * One game's trophy set for one user. [npCommId] is the set (`NPWR00000_00`). [progress] is the console's percentage on
 * a PS4; on a PS5 the share of trophies earned.
 */
data class TrophyGame(
    val npCommId: String,
    val name: String,
    val detail: String,
    val progress: Int,
    val grades: Map<Grade, GradeCount>,
    val trophies: List<Trophy>,
) {
    val earned: Int get() = grades.values.sumOf { it.earned }
    val total: Int get() = grades.values.sumOf { it.total }
}

/**
 * A user of the console: [folder] is the console's local user ID (8 hex digits under /user/home), [name] the name in its
 * username.dat. Both are account data: shown on screen only, never logged, reported or sent (docs/design.md), so
 * [toString] names neither.
 */
data class TrophyUser(val folder: String, val name: String) {
    override fun toString(): String = "TrophyUser(…)"
}

/**
 * One user's trophies. [skipped]: games (or the user's whole list) that could not be read: refused, damaged, changed
 * while being read, or no room on this device for the copy. [notSupported]: a part of theirs that is never read, and why (on
 * a PS5, [Unsupported.PS4_GAMES_ON_PS5]).
 */
data class UserTrophies(
    val user: TrophyUser,
    val games: List<TrophyGame>,
    val skipped: Int = 0,
    val notSupported: Unsupported? = null,
)

/** Why a console's trophies, or part of them, are not read. The screens word these for the user. */
enum class Unsupported {
    /** A PS5 in a build without the PS5 reader: it is in test builds only until tried on a real PS5 (docs/design.md). */
    PS5_NOT_IN_THIS_BUILD,

    /**
     * PS4 games on a PS5: their trophies are in an image sealed with a key only the console has (trophy.img and
     * sealedkey). Reading them would need code run on the console, which the TV never does.
     */
    PS4_GAMES_ON_PS5,
}

/**
 * What a read is at: [user] of the console's [users], and on a PS5 the user's [game] of [games] (a PS4's games come in
 * one file; 0 of 0). Positions only: account data does not leave the result.
 */
data class TrophyStep(val user: Int, val users: Int, val game: Int = 0, val games: Int = 0)

/** The result of reading a console's trophies. Never an exception: every failure is one of these. */
sealed interface TrophyRead {
    /** The users with a trophy list (none: no user of the console has one). */
    data class Users(val users: List<UserTrophies>) : TrophyRead

    /** The console answers but does not list /user/home (refused, or not there): whether its users have trophies is not known. */
    data object Unread : TrophyRead

    data class NotSupported(val why: Unsupported) : TrophyRead

    /** The console stopped answering mid-read (restarted, lost its jailbreak, left the network): back to its card. */
    data object ConsoleLost : TrophyRead
}

/** A picture asked of a console. Never an exception. */
sealed interface TrophyPicture {
    class Png(val bytes: ByteArray) : TrophyPicture

    /** There is none, or not one that may be read: the screen shows the grade's glyph instead. */
    data object None : TrophyPicture

    /** The console stopped answering, as [TrophyRead.ConsoleLost]. */
    data object ConsoleLost : TrophyPicture
}
