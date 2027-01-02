// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.consoles

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.ui.theme.copied
import io.github.nosferatuzodd7.orbislinktv.ui.theme.display
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.LocalTopBar
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisCard
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Underlay
import io.github.nosferatuzodd7.orbislinktv.ui.theme.corner
import io.github.nosferatuzodd7.orbislinktv.ui.theme.largest
import io.github.nosferatuzodd7.orbislinktv.ui.theme.overscanPadding
import io.github.nosferatuzodd7.orbislinktv.ui.theme.qrSize

/**
 * The tip about OrbisLink for PC, the same author's computer app: one card under the console row, the PC app's mark
 * and its name, reached only with Down from the row. OK opens [PcTipSheet]. Static, local content: no network.
 */
@Composable
internal fun PcTipCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.promo_pc_card_description)
    OrbisCard(onClick = onClick, modifier = modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = description }) {
        Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.orbislink_pc_mark_112dp), contentDescription = null, Modifier.size(112.dp))
            Column(Modifier.padding(start = 32.dp)) {
                Text(stringResource(R.string.promo_pc_name), style = MaterialTheme.typography.displaySmall.display(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.promo_pc_card_line), style = MaterialTheme.typography.bodyLarge, color = OrbisTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * The tip's details, a side sheet like a console's: the mark and name, what the PC app does and how to get it, a
 * screenshot of it (made with a fake console), the releases page as a QR code (drawn unfiltered) with
 * its address, then Close, focused first, and Don't show again, which turns the tip off (Settings > Appearance).
 */
@Composable
internal fun PcTipSheet(closeFocus: FocusRequester, onClose: () -> Unit, onDontShow: () -> Unit) {
    val colors = OrbisTheme.colors
    val type = MaterialTheme.typography
    val overscan = overscanPadding()
    val bar = LocalTopBar.current
    DisposableEffect(bar) {
        bar.covered = true
        onDispose { bar.covered = false }
    }
    val qr = ImageBitmap.imageResource(R.drawable.promo_pc_qr)
    val qrDescription = stringResource(R.string.promo_pc_qr_description)
    Box(
        Modifier
            .fillMaxSize()
            .bleed(overscan.calculateLeftPadding(LayoutDirection.Ltr), overscan.calculateBottomPadding(), overscan.calculateTopPadding())
            .semantics { this[Underlay] = listOf(SheetDim) }
            .background(SheetDim),
    ) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(TipSheetWidth)
                .raisedPanel(RoundedCornerShape(topStart = corner(20.dp), bottomStart = corner(20.dp)))
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Column(
                Modifier.weight(1f).padding(start = 48.dp, end = 48.dp, top = overscan.calculateTopPadding() + 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.orbislink_pc_mark_56dp), contentDescription = null, Modifier.size(56.dp))
                    Text(stringResource(R.string.promo_pc_name), Modifier.padding(start = 16.dp).semantics { heading() }, style = type.displaySmall)
                }
                // Large text leaves the QR no height under the details: it stands beside them then, in the screenshot's place.
                val beside = largest()
                if (!beside) Text(stringResource(R.string.promo_pc_details), style = type.bodyMedium, color = colors.textMuted)
                Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    if (beside) Text(stringResource(R.string.promo_pc_details), Modifier.weight(1f), style = type.bodyMedium, color = colors.textMuted)
                    else Image(
                        painterResource(R.drawable.promo_pc_screenshot),
                        stringResource(R.string.promo_pc_screenshot_description),
                        Modifier.width(262.dp).height(QrSize).clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop,
                    )
                    // Black modules on a light tile that is not the focus white; the quiet zone is in the image.
                    Image(
                        qr,
                        qrDescription,
                        Modifier.qrSize(qr, if (beside) 126.dp else QrSize).background(QrTile, MaterialTheme.shapes.extraSmall),
                        filterQuality = FilterQuality.None,
                    )
                }
                Text(stringResource(R.string.promo_pc_url), style = type.labelSmall.copied(), color = colors.textMuted)
            }
            SheetFoot(listOf(SheetAction(stringResource(R.string.sheet_close), closeFocus, onClick = onClose), SheetAction(stringResource(R.string.promo_dont_show), onClick = onDontShow)), TipSheetWidth)
        }
    }
}

private val TipSheetWidth = 640.dp
private val QrSize = 164.dp // 41 modules, up to 4 dp each
private val QrTile = Color.White.copy(alpha = 0.72f)
