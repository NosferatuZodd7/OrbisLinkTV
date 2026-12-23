// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import androidx.compose.ui.graphics.ImageBitmap
import io.github.nosferatuzodd7.orbislinktv.trophies.Grade
import io.github.nosferatuzodd7.orbislinktv.trophies.GradeCount
import io.github.nosferatuzodd7.orbislinktv.trophies.Trophy
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyGame
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyUser
import io.github.nosferatuzodd7.orbislinktv.trophies.Unsupported
import io.github.nosferatuzodd7.orbislinktv.trophies.UserTrophies

/** Made-up users, games and trophies for the vault's screens: no real game, trophy, person or ID. */
internal object TrophyExamples {
    const val EARNED_AT = 1_777_842_840_000L // 3 May 2026, 21:14 UTC

    fun trophy(id: Int, name: String, detail: String, grade: Grade, earned: Boolean = false, hidden: Boolean = false, at: Long? = EARNED_AT) =
        Trophy(id, 0, name, detail, grade, hidden, earned, at.takeIf { earned })

    fun game(set: String, name: String, trophies: List<Trophy>, progress: Int = if (trophies.isEmpty()) 0 else trophies.count { it.earned } * 100 / trophies.size) =
        TrophyGame(
            set, name, "", progress,
            Grade.entries.associateWith { g -> trophies.filter { it.grade == g }.let { of -> GradeCount(of.count { it.earned }, of.size) } },
            trophies,
        )

    val secret = trophy(3, "O Segredo do Farol", "Encontra a sala por baixo do farol.", Grade.SILVER, hidden = true)
    val longest = trophy(
        5, "O Colecionador Incansável de Todas as Estrelas do Arquipélago",
        "Apanha todas as estrelas das doze ilhas, incluindo as que só aparecem de noite, sem perder nenhuma vida e sem usar o mapa em nenhuma das travessias entre ilhas.",
        Grade.GOLD, earned = true,
    )

    /** A description longer than the sheet has room for with larger text (over 300 characters). */
    val wordy = longest.copy(detail = longest.detail + " Só contam as estrelas apanhadas na mesma viagem: se voltares ao porto antes da última, a contagem recomeça do zero e terás de visitar outra vez todas as ilhas, da mais pequena à maior.")
    val wordyGame get() = game("NPWR00007_00", "Crónicas do Arquipélago de Exemplo: Edição Completa de Aniversário", listOf(wordy) + exampleGame.trophies.drop(1))

    val exampleGame = game(
        "NPWR00000_00", "Jogo de Exemplo",
        listOf(
            trophy(0, "Tudo de Exemplo", "Conquista todos os outros troféus.", Grade.PLATINUM),
            trophy(1, "Primeiros Passos", "Acaba a primeira ilha.", Grade.BRONZE, earned = true),
            trophy(2, "Sem Pressa", "Fica um minuto inteiro a ver o mar.", Grade.BRONZE, earned = true, at = null),
            secret,
            trophy(4, "Mestre do Remo", "Atravessa a baía em menos de três minutos.", Grade.SILVER, earned = true),
            longest,
            trophy(6, "Guardião", "", Grade.GOLD),
            trophy(7, "Noite Clara", "Acende os quatro faróis na mesma noite.", Grade.BRONZE, earned = true, hidden = true),
            trophy(8, "Volta Completa", "Regressa à primeira ilha depois de visitares todas as outras.", Grade.SILVER),
            trophy(9, "Boa Memória", "Repete a melodia do velho pescador.", Grade.BRONZE),
        ),
    )

    /** A user with several games, by name as the vault gives them; one name too long for a card. */
    val playerOne = UserTrophies(
        TrophyUser("10000001", "PlayerOne"),
        listOf(
            game("NPWR00001_00", "Aventura de Exemplo", exampleGame.trophies.map { it.copy(earned = true, earnedAtMs = EARNED_AT) }),
            game("NPWR00002_00", "Corrida de Exemplo", exampleGame.trophies.map { it.copy(earned = false, earnedAtMs = null) }),
            game("NPWR00003_00", "Crónicas do Arquipélago de Exemplo: Edição Completa de Aniversário", exampleGame.trophies),
            exampleGame,
            game("NPWR00004_00", "Quebra-Cabeças de Exemplo", exampleGame.trophies.map { it.copy(earned = it.grade == Grade.BRONZE) }),
        ),
    )
    val playerTwo = UserTrophies(TrophyUser("10000002", "PlayerTwo"), emptyList(), skipped = 1)
    val playerThree = UserTrophies(TrophyUser("10000003", "PlayerThree"), emptyList())

    /** On a PS5: a game that could not be read, and PS4 games beside. */
    val ps5User = playerOne.copy(skipped = 2, notSupported = Unsupported.PS4_GAMES_ON_PS5)
    val ps4OnlyUser = UserTrophies(TrophyUser("10000004", "PlayerTwo"), emptyList(), notSupported = Unsupported.PS4_GAMES_ON_PS5)

    fun done(vararg users: UserTrophies) = TrophiesState.Done(TrophyRead.Users(users.toList()))

    fun many(count: Int) = game("NPWR00005_00", "Jogo Comprido", (0 until count).map { trophy(it, "Troféu $it", "Faz a tarefa $it.", Grade.BRONZE, earned = it % 2 == 0) })
}

/** Pictures given at once, and which were asked for. */
internal class FakePictures(private val picture: (TrophyArt) -> ImageBitmap? = { null }) : TrophyPictures {
    val asked = mutableSetOf<TrophyArt>()

    override fun cached(art: TrophyArt): ImageBitmap? {
        asked += art
        return picture(art)
    }

    override suspend fun load(art: TrophyArt): ImageBitmap? = cached(art)
}
