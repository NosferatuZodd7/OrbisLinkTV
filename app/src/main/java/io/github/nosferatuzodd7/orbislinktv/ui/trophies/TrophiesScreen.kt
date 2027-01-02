// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.trophies

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.pageTitleHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.own
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.trophies.Grade
import io.github.nosferatuzodd7.orbislinktv.trophies.GradeCount
import io.github.nosferatuzodd7.orbislinktv.trophies.Trophy
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyGame
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyRead
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyStep
import io.github.nosferatuzodd7.orbislinktv.trophies.TrophyUser
import io.github.nosferatuzodd7.orbislinktv.trophies.Unsupported
import io.github.nosferatuzodd7.orbislinktv.trophies.UserTrophies
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.DetailRow
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.ErrorText
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SheetAction
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.SideSheet
import io.github.nosferatuzodd7.orbislinktv.ui.consoles.drawProgress
import io.github.nosferatuzodd7.orbislinktv.ui.payloads.InfoCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusTargetHeight
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisButton
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisIcons
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.PageSign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Sign
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import io.github.nosferatuzodd7.orbislinktv.ui.theme.UiSize
import io.github.nosferatuzodd7.orbislinktv.ui.theme.figures
import io.github.nosferatuzodd7.orbislinktv.ui.theme.largest
import io.github.nosferatuzodd7.orbislinktv.ui.theme.naming
import io.github.nosferatuzodd7.orbislinktv.ui.theme.square
import java.text.DateFormat
import java.util.Date

/**
 * The Trophy Vault's one entry: every screen of it, for one unlocked console. [viewModel] reads the console it was made
 * for; [consoleName] is the console's name in the title; [onDone] goes back to the console's card (the vault's own Back
 * button, and what Back does on its first screen is left to the caller, as on the Payloads page), and is
 * also called when the console is no longer unlocked.
 */
@Composable
fun TrophiesRoute(viewModel: TrophiesViewModel, consoleName: String, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(state) { if (state == TrophiesState.Closed) onDone() }
    TrophiesScreen(consoleName, viewModel.isPs5, state, viewModel, onRetry = viewModel::refresh, onDone = onDone)
}

/**
 * Laid out as the Payloads page and the Store: the title, one quiet line, then cards three a row. The console's users
 * (skipped when there is one), a user's games by name, a game's trophies in the console's order; OK on a trophy opens the
 * console's side sheet with all of it. Every state keeps a focused control, and Back lands on the card that was opened.
 */
@Composable
internal fun TrophiesScreen(consoleName: String, isPs5: Boolean, state: TrophiesState, pictures: TrophyPictures, onRetry: () -> Unit, onDone: () -> Unit) {
    val title = MaterialTheme.typography.headlineMedium.naming(stringResource(R.string.trophies_title, consoleName), consoleName)
    val reading = state as? TrophiesState.Reading
    val done = state as? TrophiesState.Done ?: reading?.kept
    when {
        state == TrophiesState.Closed -> Page(title) {}
        done == null -> Page(title) {
            ReadingLines(reading?.step)
            Buttons(null, onDone)
        }
        else -> when (val read = done.read) {
            is TrophyRead.Users ->
                if (read.users.isEmpty()) {
                    Page(title) {
                        Text(stringResource(R.string.trophies_none))
                        Buttons(null, onDone)
                    }
                } else {
                    // Where one was is by position in the first read; what is read again after it keeps the users' order.
                    key(done.first) { Users(title, isPs5, read.users, reading, pictures, onRetry, onDone) }
                }
            is TrophyRead.NotSupported -> Page(title) {
                Text(stringResource(read.why.text()))
                Buttons(null, onDone)
            }
            TrophyRead.Unread -> Page(title) {
                ErrorText(stringResource(R.string.trophies_users_unread))
                Buttons(onRetry, onDone)
            }
            TrophyRead.ConsoleLost -> Page(title) {
                ErrorText(stringResource(R.string.trophies_lost))
                Buttons(onRetry, onDone)
            }
        }
    }
}

/** Two lines from the start: the button under them does not move when the first step is known. */
@Composable
private fun ReadingLines(step: TrophyStep?) = Column {
    Text(stringResource(R.string.trophies_reading))
    Text(step?.text() ?: stringResource(R.string.trophies_reading_start), style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted)
}

/**
 * Where a list was left: its scroll, and the card the focus goes to when the list is next shown (the first, to begin
 * with). [last] is the item last focused, [focused] whether the focus is still in the list.
 */
private class Place {
    val list = LazyListState()
    var focus by mutableStateOf<Int?>(0)
    var last: Any? = null
    var focused = false
}

@Composable
private fun Users(title: AnnotatedString, isPs5: Boolean, users: List<UserTrophies>, reading: TrophiesState.Reading?, pictures: TrophyPictures, onRetry: () -> Unit, onDone: () -> Unit) {
    val several = users.size > 1
    var user by remember { mutableStateOf(if (several) null else 0) }
    var game by remember { mutableStateOf<TrophyGame?>(null) } // itself, not its position: more games may come while it is open
    val usersPlace = remember { Place() }
    val gamesPlace = remember(user) { Place() }
    val leaveUser = { usersPlace.focus = user; user = null }
    // One level at a time; on the first one the caller's own Back leaves the vault.
    BackHandler(enabled = several && user != null, onBack = leaveUser)
    val leaveGame = { gamesPlace.focus = user?.let(users::get)?.games?.indexOf(game)?.coerceAtLeast(0); game = null }
    BackHandler(enabled = game != null, onBack = leaveGame)

    val of = user?.let(users::get)
    val shown = game
    val again = reading.takeIf { of != null && of.skipped > 0 } // what was not read of this user is asked for now
    when {
        of == null -> Page(title, listOfNotNull(stringResource(R.string.trophies_choose_user), ps5Notice(isPs5))) {
            Cards(users, usersPlace) { i, item, modifier -> UserCard(item, { user = i }, modifier) }
        }
        shown != null -> GamePage(shown, of.user, pictures, onBack = leaveGame)
        of.games.isEmpty() -> Page(title, listOfNotNull(ps5Notice(isPs5))) {
            // Nothing to list, and why: not read is not the same as nothing there.
            if (again != null) ReadingLines(again.step) else if (of.skipped > 0) ErrorText(stringResource(R.string.trophies_user_unread, of.user.label()))
            of.notSupported?.let { Text(stringResource(it.text())) }
            if (of.skipped == 0 && of.notSupported == null) Text(stringResource(R.string.trophies_user_empty))
            Buttons(onRetry.takeIf { of.skipped > 0 && again == null }, if (several) leaveUser else onDone)
        }
        else -> Page(
            title,
            listOfNotNull(
                listOf(of.user.label(), games(of.games.size), earned(of)).joinToString(SEPARATOR),
                if (again != null) listOf(stringResource(R.string.trophies_reading), again.step?.text() ?: stringResource(R.string.trophies_reading_start)).joinToString(SEPARATOR)
                else of.skipped.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.trophies_games_skipped, it, it) },
                of.notSupported?.let { stringResource(it.text()) },
                ps5Notice(isPs5),
            ),
            gap = if (largest()) Spacing.Small else Spacing.Medium,
            // Pressed, it goes: the focus goes back to the card it came from.
            onRetry = { gamesPlace.focus = of.games.indexOf(gamesPlace.last).coerceAtLeast(0); onRetry() }.takeIf { of.skipped > 0 && again == null },
        ) {
            Cards(of.games, gamesPlace) { _, item, modifier -> GameCard(item, pictures, { game = item }, modifier) }
        }
    }
}

/** A page as the Payloads one: the title, with Try again beside it when it can help (its quiet lines need the whole width), those lines, then [content]. */
@Composable
private fun Page(title: AnnotatedString, lines: List<String> = emptyList(), titleLines: Int = 2, gap: Dp = Spacing.Medium, onRetry: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f, fill = false).pageTitleHeight(), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
                PageSign(Sign.Trophies)
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            }
            if (onRetry != null) OrbisButton(onClick = onRetry, compact = true) { Text(stringResource(R.string.payloads_retry)) }
        }
        if (lines.isNotEmpty()) Column {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = OrbisTheme.colors.textMuted) }
        }
        content()
    }
}

/** A state's buttons: Try again when it can help, then Back; the first one has the focus. */
@Composable
private fun Buttons(onRetry: (() -> Unit)?, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(onRetry == null) { first.requestFocus() }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        if (onRetry != null) OrbisButton(onClick = onRetry, modifier = Modifier.focusRequester(first), main = true) { Text(stringResource(R.string.payloads_retry)) }
        OrbisButton(onClick = onBack, modifier = if (onRetry == null) Modifier.focusRequester(first) else Modifier) { Text(stringResource(R.string.payloads_back)) }
    }
}

/** [items] as cards three a row, as on the Payloads page. More of them may come among those shown: the focus stays on its item. */
@Composable
private fun <T> Cards(items: List<T>, place: Place, card: @Composable (Int, T, Modifier) -> Unit) {
    val rows = (items.size + COLUMNS - 1) / COLUMNS
    LaunchedEffect(items) { items.indexOf(place.last).let { if (place.focused && it >= 0) place.focus = it } }
    LaunchedEffect(place.focus) {
        val row = (place.focus ?: return@LaunchedEffect) / COLUMNS
        if (place.list.layoutInfo.visibleItemsInfo.none { it.index == row }) place.list.scrollToItem(row)
    }
    // Room above and below for a focused card's growth.
    LazyColumn(Modifier.onFocusChanged { place.focused = it.hasFocus }, state = place.list, contentPadding = PaddingValues(vertical = Spacing.Medium), verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        items(rows, key = { it }) { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                for (i in row * COLUMNS until (row + 1) * COLUMNS) {
                    val item = items.getOrNull(i)
                    if (item == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(place.focus) { if (place.focus == i) { focus.requestFocus(); place.focus = null } }
                        card(i, item, Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (it.hasFocus) place.last = item }.focusRequester(focus))
                    }
                }
            }
        }
    }
}

private const val COLUMNS = 3

@Composable
private fun UserCard(item: UserTrophies, onClick: () -> Unit, modifier: Modifier) {
    val colors = OrbisTheme.colors
    val unread = item.games.isEmpty() && item.skipped > 0
    InfoCard(
        title = item.user.label(),
        description = when {
            unread -> stringResource(R.string.trophies_card_unread)
            item.games.isNotEmpty() -> games(item.games.size)
            else -> stringResource(if (item.notSupported != null) R.string.trophies_card_ps4 else R.string.trophies_user_empty)
        },
        tags = listOfNotNull(if (unread) stringResource(R.string.trophies_unread) else earned(item).takeIf { item.games.isNotEmpty() }),
        tone = if (unread) colors.warn else colors.textMuted,
        icon = if (unread) OrbisIcons.Alert else null,
        onClick = onClick,
        modifier = modifier,
        tagLines = 2,
    )
}

/** Payloads' card with a picture beside its title, for the games and the trophies. */
@Composable
private fun PictureCard(title: String, picture: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier, titleLines: Int = 2, content: @Composable ColumnScope.() -> Unit) {
    OrbisCard(onClick, modifier.heightIn(min = FocusTargetHeight)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                picture()
                // Android breaks a word anywhere before it breaks it at its own hyphen, unless told that it may.
                Text(if (largest()) title.replace("-", "-\u200B") else title, style = MaterialTheme.typography.titleSmall, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            }
            content()
        }
    }
}

@Composable
private fun GameCard(game: TrophyGame, pictures: TrophyPictures, onClick: () -> Unit, modifier: Modifier) {
    val colors = OrbisTheme.colors
    val style = MaterialTheme.typography.labelMedium.figures()
    PictureCard(game.label(), { Picture(TrophyArt(game.npCommId), pictures, if (OrbisTheme.uiSize == UiSize.Large) GamePictureLarge else GamePicture, Grade.PLATINUM, dim = true) }, onClick, modifier, titleLines = if (largest()) 3 else 2) {
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
            val square = square
            Spacer(Modifier.weight(1f).height(3.dp).drawBehind { drawProgress(if (colors.own) colors.text else colors.accent, 0f, 0f, size.width, 0f, square, fraction = game.progress.coerceIn(0, 100) / 100f) })
            Text(stringResource(R.string.trophies_percent, game.progress), style = style)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
            Grade.entries.forEach { grade ->
                val count = game.grades[grade] ?: GradeCount(0, 0)
                val words = stringResource(R.string.trophies_grade_count, stringResource(grade.label()), count.earned, count.total)
                Row(Modifier.clearAndSetSemantics { contentDescription = words }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TrophyGlyph(grade, 22.dp, dim = count.earned == 0)
                    Text(count.earned.toString(), style = style, color = colors.textMuted)
                }
            }
        }
    }
}

/** One game: whose trophies and how far, what was earned of each grade in words (which its cards' cups then stand for), and every trophy. */
@Composable
private fun GamePage(game: TrophyGame, user: TrophyUser, pictures: TrophyPictures, onBack: () -> Unit) {
    var open by remember { mutableStateOf<Int?>(null) }
    val place = remember { Place() }
    val close = { place.focus = open; open = null }
    BackHandler(enabled = open != null, onBack = close)
    Box(Modifier.fillMaxSize()) {
        Page(
            game.label().let { MaterialTheme.typography.headlineMedium.naming(it, it) },
            listOf(listOf(user.label(), stringResource(R.string.trophies_percent, game.progress), pluralStringResource(R.plurals.trophies_of, game.total, game.earned, game.total)).joinToString(SEPARATOR)),
            // Two lines would leave the list less room than one card takes: the game's own card has the name in three.
            titleLines = if (largest()) 1 else 2,
            gap = if (largest()) Spacing.Small else Spacing.Medium,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.XLarge)) {
                Grade.entries.forEach { grade ->
                    val count = game.grades[grade] ?: GradeCount(0, 0)
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Small), verticalAlignment = Alignment.CenterVertically) {
                        // A grade the game does not have is quiet, as on the PC.
                        TrophyGlyph(grade, 22.dp, dim = count.total == 0)
                        Text(
                            stringResource(R.string.trophies_grade_count, stringResource(grade.label()), count.earned, count.total),
                            style = MaterialTheme.typography.labelMedium, color = if (count.total == 0) OrbisTheme.colors.textMuted else OrbisTheme.colors.text,
                        )
                    }
                }
            }
            if (game.trophies.isEmpty()) {
                Text(stringResource(R.string.trophies_game_empty))
                Buttons(null, onBack)
            } else {
                Cards(game.trophies, place) { i, trophy, modifier -> TrophyCard(game, trophy, pictures, { open = i }, modifier) }
            }
        }
        open?.let { i -> TrophySheet(game, i, pictures, close) }
    }
}

/** Not earned and marked hidden on the console: its name, description and picture wait for the person to ask. */
private val Trophy.concealed get() = hidden && !earned

@Composable
private fun TrophyCard(game: TrophyGame, trophy: Trophy, pictures: TrophyPictures, onClick: () -> Unit, modifier: Modifier) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val picture = @Composable { Picture(TrophyArt(game.npCommId, trophy.id).takeUnless { trophy.concealed }, pictures, TrophyPictureSize, trophy.grade, dim = !trophy.earned) }
    PictureCard(if (trophy.concealed) stringResource(R.string.trophies_hidden) else trophy.label(), picture, onClick, modifier) {
        Text(
            if (trophy.concealed) stringResource(R.string.trophies_hidden_card) else trophy.detail.ifBlank { stringResource(R.string.payloads_no_description) },
            style = type.bodySmall, color = colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TrophyGlyph(trophy.grade, 22.dp, dim = !trophy.earned)
            Text(
                listOf(stringResource(trophy.grade.label()), if (trophy.earned) date(trophy, withTime = false) else stringResource(R.string.trophies_not_earned)).joinToString(SEPARATOR),
                style = type.labelMedium, color = if (trophy.earned) colors.text else colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One trophy in full, in the console's side sheet. A hidden one shows only its grade until Show it. */
@Composable
private fun TrophySheet(game: TrophyGame, index: Int, pictures: TrophyPictures, onClose: () -> Unit) {
    val trophy = game.trophies[index]
    var concealed by remember { mutableStateOf(trophy.concealed) }
    val first = remember { FocusRequester() }
    LaunchedEffect(concealed) { first.requestFocus() } // Show it, then Close once it is shown
    val type = MaterialTheme.typography
    SideSheet {
        Text(if (concealed) stringResource(R.string.trophies_hidden) else trophy.label(), Modifier.semantics { heading() }, style = type.displaySmall)
        Text(
            if (concealed) stringResource(R.string.trophies_hidden_sheet) else trophy.detail.ifBlank { stringResource(R.string.payloads_no_description) },
            style = type.bodyMedium, color = OrbisTheme.colors.textMuted,
        )
        // Side by side, so a long name and description still fit a 540 dp screen with larger text.
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
            Picture(TrophyArt(game.npCommId, trophy.id).takeUnless { concealed }, pictures, SheetPicture, trophy.grade, dim = !trophy.earned)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Small)) {
                val number = stringResource(R.string.trophies_number_value, index + 1, game.trophies.size)
                DetailRow(R.string.trophies_number, stringResource(trophy.grade.label()) + SEPARATOR + number)
                DetailRow(R.string.trophies_earned, if (trophy.earned) date(trophy, withTime = true) else stringResource(R.string.trophies_not_yet))
                DetailRow(R.string.trophies_game, game.label()) // whole here, however long
            }
        }
        listOfNotNull(
            if (concealed) SheetAction(stringResource(R.string.trophies_show), first) { concealed = false } else null,
            SheetAction(stringResource(R.string.sheet_close), first.takeUnless { concealed }, onClick = onClose),
        )
    }
}

private val GamePicture = DpSize(64.dp, 36.dp) // the console's game pictures are 16:9
private val GamePictureLarge = DpSize(48.dp, 27.dp) // there a title needs the room, or its longest words break
private val TrophyPictureSize = DpSize(48.dp, 48.dp)
private val SheetPicture = DpSize(96.dp, 96.dp)

/** [art], loaded while this is on screen; until then, or when there is none (null: not to be shown), the [grade]'s cup. */
@Composable
private fun Picture(art: TrophyArt?, pictures: TrophyPictures, size: DpSize, grade: Grade, dim: Boolean) {
    Box(Modifier.size(size).clip(MaterialTheme.shapes.extraSmall).background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        val image by produceState(art?.let(pictures::cached), art) { value = art?.let { pictures.load(it) } }
        image?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: TrophyGlyph(grade, size.height * 0.6f, dim = dim)
    }
}

private const val SEPARATOR = "  ·  "

@Composable
private fun ps5Notice(isPs5: Boolean): String? = if (isPs5) stringResource(R.string.trophies_ps5_test) else null

@Composable
private fun games(count: Int) = pluralStringResource(R.plurals.trophies_games, count, count)

@Composable
private fun earned(user: UserTrophies): String = user.games.sumOf { it.earned }.let { pluralStringResource(R.plurals.trophies_earned_count, it, it) }

@Composable
private fun TrophyStep.text(): String =
    if (games == 0) stringResource(R.string.trophies_reading_user, user, users) else stringResource(R.string.trophies_reading_game, user, users, game, games)

@Composable
private fun date(trophy: Trophy, withTime: Boolean): String {
    val at = trophy.earnedAtMs ?: return stringResource(R.string.trophies_earned)
    val locale = LocalConfiguration.current.locales[0]
    val format = if (withTime) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale) else DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
    return format.format(Date(at))
}

/** The name in their username.dat, else the console's own ID for them, as the PC app shows it. On screen only. */
private fun TrophyUser.label() = name.ifBlank { folder }

private fun TrophyGame.label() = name.ifBlank { npCommId }

@Composable
private fun Trophy.label() = name.ifBlank { stringResource(R.string.trophies_unnamed, id + 1) }

@StringRes
private fun Grade.label() = when (this) {
    Grade.PLATINUM -> R.string.trophies_platinum
    Grade.GOLD -> R.string.trophies_gold
    Grade.SILVER -> R.string.trophies_silver
    Grade.BRONZE -> R.string.trophies_bronze
}

@StringRes
private fun Unsupported.text() = when (this) {
    Unsupported.PS5_NOT_IN_THIS_BUILD -> R.string.trophies_ps5_build
    Unsupported.PS4_GAMES_ON_PS5 -> R.string.trophies_ps4_on_ps5
}
