// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.Typography
import io.github.nosferatuzodd7.orbislinktv.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Tactical, Ember and Bloom (docs/design.md, "Themes"): the values OrbisLink has on every device. What is not here is the app's own.

private val TacticalColors = OrbisColors(
    background = Color(0xFF060405),
    panel = Color(0xFF0F0809),
    panelAlt = Color(0xFF12090A),
    glass = Color(0xFF0B0607),
    glassRaised = Color(0xFF12090A),
    focus = Color.Unspecified,
    onFocus = Color.Unspecified,
    text = Color(0xFFF4E8DC),
    textMuted = Color(0xFFB9ADA3),
    accent = Color(0xFFF08724),
    accent2 = Color(0xFFF59A3E),
    ok = Color(0xFF5EE39B),
    warn = Color(0xFFF2C230),
    error = Color(0xFFF0382E),
    ring = Color(0xFFFFF3E4),
    edge = Color(0x73F08724),
    outline = Color(0xFFF08724),
    control = Color(0xFFF59A3E),
    outlineSmall = Color(0xFFB86A22),
    main = Color(0xFFF08724),
    onMain = Color(0xFF060405),
    field = Color(0xFF060405),
    fieldEdge = Color(0xFFB86A22),
    chosen = Color(0xFF2B1607),
    pick = Color(0xFFF08724),
    onPick = Color(0xFF060405),
    pickEdge = Color(0xFFF08724),
    divider = Color(0x3DF08724),
    danger = Color(0xFFFF7A70),
    dangerEdge = Color(0xFFE3352B),
    delete = Color(0xFFE3352B),
    onDelete = Color(0xFF0A0102),
    info = Color(0xFF4C96FF),
    hen = Color(0xFFC2B5A8),
    tag = Color(0x24F08724),
    second = 0.8f,
    title = Color(0xFFF59A3E),
    cover = Color(0xFFF0A860),
    foot = Color(0xFF0B0607),
)

private val EmberColors = OrbisColors(
    background = Color(0xFF0B0A09),
    panel = Color(0xFF181614),
    panelAlt = Color(0xFF211E1B),
    glass = Color(0xFF2A2622),
    glassRaised = Color(0xFF211E1B),
    focus = Color.Unspecified,
    onFocus = Color.Unspecified,
    text = Color(0xFFE8E2D8),
    textMuted = Color(0xFFAAA39A),
    accent = Color(0xFFFF9B38),
    accent2 = Color(0xFFF0A457),
    ok = Color(0xFF7DBB87),
    warn = Color(0xFFE6CB5A),
    error = Color(0xFFDE7466),
    ring = Color(0xFFFFD9A0),
    edge = Color(0x26E9BD72),
    outline = Color(0x2EE9BD72),
    main = Color(0xFFD88A32),
    onMain = Color(0xFF160C04),
    field = Color(0xFF0D0B0A),
    fieldEdge = Color(0xFF85766A),
    chosen = Color(0xFF291E14),
    pickEdge = Color(0xFFD88A32),
    divider = Color(0x21E9BD72),
    danger = Color(0xFFEDA79B),
    dangerEdge = Color(0x99D9655A),
    delete = Color(0xFFC2402B),
    onDelete = Color(0xFFFFF4F0),
    info = Color(0xFF8FA9BC),
    hen = Color(0xFFC9BBA6),
    tag = Color(0x14FFE9C8),
    second = 0.8f,
    cover = Color(0xFFE8B080),
    foot = Color(0xFF100F0D),
)

private val BloomColors = OrbisColors(
    background = Color(0xFF0B090B),
    panel = Color(0xFF181417),
    panelAlt = Color(0xFF201A1E),
    glass = Color(0xFF282126),
    glassRaised = Color(0xFF201A1E),
    focus = Color.Unspecified,
    onFocus = Color.Unspecified,
    text = Color(0xFFEFE4E8),
    textMuted = Color(0xFFB3A4AB),
    accent = Color(0xFFF2789F),
    accent2 = Color(0xFFF48FB0),
    ok = Color(0xFF7FBF88),
    warn = Color(0xFFE6CB5A),
    error = Color(0xFFF0564A),
    ring = Color(0xFFFFD3E1),
    edge = Color(0x26F2B8CB),
    outline = Color(0x2EF2B8CB),
    main = Color(0xFFE8729A),
    onMain = Color(0xFF1D060E),
    field = Color(0xFF0C0A0C),
    fieldEdge = Color(0xFF96768A),
    chosen = Color(0xFF2B1720),
    pickEdge = Color(0xFFE0668E),
    divider = Color(0x21F2B8CB),
    danger = Color(0xFFFF9A8F),
    dangerEdge = Color(0x99F0564A),
    delete = Color(0xFFC73A24),
    onDelete = Color(0xFFFFF4F0),
    info = Color(0xFFA5A3D2),
    hen = Color(0xFFCDB6C0),
    tag = Color(0x14FFD9E4),
    second = 0.8f,
    cover = Color(0xFFE8A0B8),
    foot = Color(0xFF0F0C0F),
)

/** Null for the app's own look, whose colours follow its accent ([orbisColors]). */
internal val Theme.colors
    get() = when (this) {
        Theme.Premiere -> null
        Theme.Tactical -> TacticalColors
        Theme.Ember -> EmberColors
        Theme.Bloom -> BloomColors
    }

private val Barlow = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Normal),
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

/** Its small letters are drawn as capitals (scripts/make-caps-fonts.py): the text stays as it is written, for whoever hears it. */
private val BarlowCapitals = FontFamily(Font(R.font.barlow_condensed_semibold_caps, FontWeight.SemiBold), Font(R.font.barlow_condensed_bold_caps, FontWeight.Bold))

private val ShareTechMono = FontFamily(Font(R.font.share_tech_mono_regular))
private val Garamond = FontFamily(Font(R.font.eb_garamond_semibold, FontWeight.SemiBold))
private val Shippori = FontFamily(Font(R.font.shippori_mincho_b1_signs))

/** The app's type in [theme]: its sizes stay, and so do the lines' heights but a title's, by the little its letters need ([tight]). */
internal fun Typography.of(theme: Theme, title: Color): Typography = when (theme) {
    Theme.Premiere -> this
    Theme.Tactical -> {
        fun TextStyle.text() = copy(fontFamily = Barlow, fontWeight = FontWeight.Medium)
        fun TextStyle.label() = copy(fontFamily = BarlowCapitals, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        fun TextStyle.title() = copy(fontFamily = BarlowCapitals, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp, color = title).tight(1.11f)
        fun TextStyle.name() = copy(fontFamily = Barlow, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp).tight(1.11f)
        Typography(
            displayLarge = displayLarge.name(),
            displayMedium = displayMedium.title(),
            displaySmall = displaySmall.name(),
            headlineLarge = headlineLarge.title(),
            headlineMedium = headlineMedium.title(),
            headlineSmall = headlineSmall.name(),
            titleLarge = titleLarge.copy(fontFamily = Barlow),
            titleMedium = titleMedium.copy(fontFamily = Barlow),
            titleSmall = titleSmall.copy(fontFamily = Barlow),
            bodyLarge = bodyLarge.text(),
            bodyMedium = bodyMedium.text(),
            bodySmall = bodySmall.text(),
            labelLarge = labelLarge.label(),
            labelMedium = labelMedium.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold), // captions too: [asButton]
            labelSmall = labelSmall.text(),
        )
    }
    Theme.Ember, Theme.Bloom -> {
        fun TextStyle.title() = copy(fontFamily = Garamond, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp).tight(1.14f)
        copy(displayMedium = displayMedium.title(), displaySmall = displaySmall.title(), headlineLarge = headlineLarge.title(), headlineMedium = headlineMedium.title())
    }
}

/** A theme's faces leave much air over their letters, which would push what is under a title down: its line is as high as the letters, [leading] times their size, and no less, as a text is cut at its edges. */
private fun TextStyle.tight(leading: Float) = copy(lineHeight = maxOf(lineHeight.value, fontSize.value * leading).sp, lineHeightStyle = TightLines)

/** Top: what a line loses, it loses over its letters. */
private val TightLines = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.Both, LineHeightStyle.Mode.Tight)

private val TextStyle.tactical get() = fontFamily == Barlow || fontFamily == BarlowCapitals || fontFamily == ShareTechMono

/**
 * A theme's one recipe for the title of a sheet, a question or a window of the stream's: its face, its weight and its
 * spacing, in the size the place has; what it asks is never in capitals. The app's own look keeps each place's style.
 */
@Composable
internal fun TextStyle.asTitle() = like(MaterialTheme.typography.displaySmall)

/** The same for the title of a place inside a page: a section of the settings. */
@Composable
internal fun TextStyle.asPlace() = like(MaterialTheme.typography.headlineMedium)

/** The same for the name over a group of rows or cards, in the accent; capitals in Tactical. */
@Composable
internal fun TextStyle.asGroup() = when (OrbisTheme.appearance.theme) {
    Theme.Premiere -> this
    Theme.Tactical -> copy(fontFamily = BarlowCapitals, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp, color = OrbisTheme.colors.accent2)
    else -> copy(color = OrbisTheme.colors.accent2)
}

@Composable
private fun TextStyle.like(level: TextStyle) =
    if (OrbisTheme.appearance.theme == Theme.Premiere) this else copy(fontFamily = level.fontFamily, fontWeight = level.fontWeight, letterSpacing = level.letterSpacing, color = level.color, lineHeightStyle = level.lineHeightStyle)

/** For what a person wrote, or a file's own name: its capitals are never more than those of the text, nor spaced as they are. */
internal fun TextStyle.asWritten() = if (fontFamily == BarlowCapitals) copy(fontFamily = Barlow, letterSpacing = 0.sp) else this

/** For the words of a button set in a caption's size. */
internal fun TextStyle.asButton() = if (tactical) copy(fontFamily = BarlowCapitals, letterSpacing = 0.8.sp) else this

/** For figures that change or stand one under another. */
internal fun TextStyle.figures() = if (tactical) copy(fontFamily = ShareTechMono, letterSpacing = 0.sp) else copy(fontFeatureSettings = "tnum")

/** For what is copied or compared: addresses, ports, versions. */
internal fun TextStyle.mono() = copy(fontFamily = if (tactical) ShareTechMono else MonoFamily)

/** For an address, an identifier, a path, a size, a port or a file's name; the app's own look writes it as the words around it. */
@Composable
internal fun TextStyle.copied() = if (OrbisTheme.appearance.theme == Theme.Premiere) this else mono()

/** [text] in this style, and the [part] of it that is copied or compared as [copied] has it. */
@Composable
internal fun TextStyle.copying(text: String, part: String): AnnotatedString = buildAnnotatedString {
    append(text)
    val at = text.indexOf(part)
    val face = copied().fontFamily
    if (at >= 0 && face != fontFamily) addStyle(SpanStyle(fontFamily = face, letterSpacing = 0.sp), at, at + part.length)
}

/** [text] in this style, and the addresses in it, which tell two consoles of one name apart, as [copied] has them. */
@Composable
internal fun TextStyle.addressed(text: CharSequence): AnnotatedString {
    val face = copied().fontFamily
    return buildAnnotatedString {
        append(text)
        if (face != fontFamily) for (at in Address.findAll(text)) addStyle(SpanStyle(fontFamily = face, letterSpacing = 0.sp), at.range.first, at.range.last + 1)
    }
}

private val Address = Regex("""\d+(\.\d+){3}""")

/** [text] in this style, and its percentages, sizes and versions as [figures] has them; the words around them stay words. */
internal fun TextStyle.counting(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    if (tactical) for (number in Counted.findAll(text)) addStyle(SpanStyle(fontFamily = ShareTechMono, letterSpacing = 0.sp), number.range.first, number.range.last + 1)
}

private val Counted = Regex("""\d+([.,]\d+)*[ \u00A0]?(%|[kKMGT]?B\b)|\d+(\.\d+)+""")

/** For the app's own name, a console's on its tile and a card's of another app. */
internal fun TextStyle.display() = if (tactical) copy(fontFamily = Barlow, fontWeight = FontWeight.Bold) else copy(fontFamily = DisplayFamily, fontWeight = FontWeight.ExtraBold)

/** [text] in this style, and the [name] in it as its owner wrote it; where the title has a colour, that is a place's and the name is in the text's. A name comes last, also where the page is called the same. */
internal fun TextStyle.naming(text: String, name: String): AnnotatedString = buildAnnotatedString {
    append(text)
    val at = text.lastIndexOf(name)
    if (fontFamily == BarlowCapitals && name.isNotEmpty() && at >= 0) addStyle(SpanStyle(fontFamily = Barlow, letterSpacing = 0.sp, color = if (color.isUnspecified) color else TacticalColors.text), at, at + name.length)
}

/** A page's name takes the height it has in the app's own look (1.08): a full page has no room to spare under it. Its accents go over its top, outside what cuts a text. */
@Composable
internal fun Modifier.pageTitleHeight(): Modifier {
    if (OrbisTheme.appearance.theme == Theme.Premiere) return this
    val leading = with(MaterialTheme.typography.headlineMedium) { lineHeight.value / fontSize.value }
    return layout { measurable, constraints ->
        val placed = measurable.measure(constraints)
        val height = (placed.height * 1.08f / leading).roundToInt()
        layout(placed.width, height) { placed.place(0, height - placed.height) }
    }
}

/** A page's name and, in Tactical, its [sign] before it, which no screen reader reads: it says nothing more. */
@Composable
internal fun PageTitle(text: String, sign: String, modifier: Modifier = Modifier, name: String = "", maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis) {
    val style = MaterialTheme.typography.headlineMedium
    val title = @Composable { around: Modifier -> Text(style.naming(text, name), around, style = style, maxLines = maxLines, overflow = overflow) }
    if (OrbisTheme.appearance.theme != Theme.Tactical) return title(modifier.pageTitleHeight())
    Row(Modifier.pageTitleHeight(), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium), verticalAlignment = Alignment.CenterVertically) {
        PageSign(sign)
        title(modifier)
    }
}

/** One of Tactical's signs, for a [title] in a row of its own, or a page's name in the navigation; nothing in another look. */
@Composable
internal fun PageSign(sign: String, title: TextStyle = MaterialTheme.typography.headlineMedium) {
    if (OrbisTheme.appearance.theme != Theme.Tactical) return
    Text(
        sign,
        Modifier.clearAndSetSemantics {},
        style = TextStyle(fontFamily = Shippori, fontSize = title.fontSize * 0.8f, lineHeight = title.lineHeight, lineHeightStyle = TightLines, textGeometricTransform = TextGeometricTransform(scaleX = 0.78f)),
        color = OrbisTheme.colors.textMuted,
        maxLines = 1,
    )
}

/** Tactical's signs, one for each page's name ([PageTitle]). */
internal object Sign {
    const val Store = "配給"
    const val Trophies = "勲章"
    const val Payloads = "装填"
    const val Nova = "新星"
    const val Transfers = "転送"
    const val Settings = "設定"
    const val Consoles = "端末"
}

/** A frame's, a field's or a button's line; twice that around what is chosen. */
internal val EdgeWidth = 1.dp

/** A theme's line just inside a card, a panel or, as [edge], a field; nothing in the app's own look. */
internal fun Modifier.edged(c: OrbisColors, shape: Shape, edge: Color = c.edge) = if (c.own) this else drawWithContent { drawContent(); line(shape, edge, EdgeWidth.toPx()) }

/**
 * What a theme draws around a control, and the app's own look does not: its [edge], and its ring outside it while it has
 * the focus, which changes nothing else of it but its size.
 */
@Composable
internal fun Modifier.outlined(focused: () -> Boolean, shape: Shape, edge: Color, width: Dp = EdgeWidth): Modifier {
    if (OrbisTheme.appearance.theme == Theme.Premiere) return this
    val ring = OrbisTheme.colors.ring
    return drawWithContent {
        drawContent()
        if (edge != Color.Transparent) line(shape, edge, width.toPx())
        if (focused()) line(shape, ring, FocusBorderWidth.toPx(), out = (FocusRingGap + FocusBorderWidth).toPx())
    }
}

/** A line [width] px wide along [shape]'s edge: inside it, or [out] px outside. */
private fun DrawScope.line(shape: Shape, color: Color, width: Float, out: Float = 0f) {
    val by = out - width / 2 // the stroke is centred on its path
    val corner = (shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)?.run { maxOf(roundRect.topLeftCornerRadius.x, roundRect.bottomLeftCornerRadius.x) + by } ?: 0f
    drawRoundRect(color, Offset(-by, -by), Size(size.width + 2 * by, size.height + 2 * by), CornerRadius(corner), Stroke(width))
}

/** Where the caution band is, for tests. */
internal val Cautioned = SemanticsPropertyKey<Unit>("Cautioned")

/** Tactical's caution band over a warning or a question that changes something, and nothing else: stripes at 45 degrees, which never move. */
@Composable
internal fun Modifier.cautioned(asks: Boolean = true): Modifier {
    if (!asks || !square) return this
    val dark = OrbisTheme.colors.background
    return semantics { this[Cautioned] = Unit }.drawWithContent {
        drawContent()
        val high = CautionHeight.toPx()
        clipRect(bottom = high) {
            drawRect(Caution, size = Size(size.width, high))
            val stripe = Path()
            var x = 0f
            while (x < size.width + high) {
                stripe.moveTo(x, 0f)
                stripe.lineTo(x + high, 0f)
                stripe.lineTo(x, high)
                stripe.lineTo(x - high, high)
                stripe.close()
                x += 2 * high
            }
            drawPath(stripe, dark)
        }
    }
}

/** A round mark on a canvas (a knob, a light): a square where nothing is round ([square]). */
internal fun DrawScope.mark(square: Boolean, color: Color, radius: Float, center: Offset, alpha: Float = 1f, style: DrawStyle = Fill) =
    if (square) drawRect(color, center - Offset(radius, radius), Size(2 * radius, 2 * radius), alpha, style) else drawCircle(color, radius, center, alpha, style)

/** The consoles' grey pictures in a theme's own [cover][OrbisColors.cover]: their light, of that colour. Null leaves them as they are. */
internal fun coverTint(cover: Color): ColorFilter? = if (cover.isUnspecified) null else ColorFilter.colorMatrix(ColorMatrix(FloatArray(20).also {
    for ((row, c) in listOf(cover.red, cover.green, cover.blue).withIndex()) { it[row * 5] = 0.2126f * c; it[row * 5 + 1] = 0.7152f * c; it[row * 5 + 2] = 0.0722f * c }
    it[18] = 1f
}))

internal val CautionHeight = 8.dp
private val Caution = Color(0xFFEAA626)

/** Behind everything in a theme, in place of the app's own backdrop and its scrims: dark enough by itself for any text (ThemesTest). */
@Composable
internal fun ThemeBackdrop(theme: Theme) {
    val c = theme.colors ?: return
    Box(
        Modifier.fillMaxSize().then(
            if (theme == Theme.Tactical) Modifier.drawWithCache {
                val field = hexagons(size.width.toInt(), size.height.toInt(), 22.dp.toPx())
                onDrawBehind { drawRect(c.background); drawImage(field, colorFilter = ColorFilter.tint(c.accent)) }
            } else Modifier.drawBehind { drawRect(c.background); cornerLight(if (theme == Theme.Ember) EmberLight else BloomLight) },
        ),
    )
}

internal val EmberLight = Color(0xFF96521C).copy(alpha = 0.34f)
internal val BloomLight = Color(0xFF962C54).copy(alpha = 0.30f)

/** The fire's light, or the rose's, from under the bottom right corner. */
private fun DrawScope.cornerLight(color: Color) {
    val center = Offset(size.width, size.height * 1.05f)
    val wide = size.width * 0.85f
    scale(1f, size.height * 0.95f / wide, center) { drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, wide), wide, center) }
}

internal const val HexagonLight = 0.57f

/** A faint field of hexagons of [side] px, a few of them lit: strong at the top right, gone towards the bottom left. Its light alone, drawn once. */
internal fun hexagons(width: Int, height: Int, side: Float): ImageBitmap {
    val field = ImageBitmap(maxOf(width, 1), maxOf(height, 1), ImageBitmapConfig.Alpha8)
    val canvas = Canvas(field)
    val lit = Random(11)
    val (across, down) = side * sqrt(3f) to side * 1.5f
    val line = Paint().apply { style = PaintingStyle.Stroke; strokeWidth = side / 29 }
    val fill = Paint()
    fun hexagon(x: Float, y: Float, radius: Float) = Path().apply {
        for (i in 0..5) { val a = PI / 3 * i; lineOrMove(i, x + radius * sin(a).toFloat(), y - radius * cos(a).toFloat()) }
        close()
    }
    for (row in -1..(height / down).toInt() + 1) for (column in -1..(width / across).toInt() + 1) {
        val x = (column + (row and 1) / 2f) * across
        val y = row * down
        val reach = (1.15f - hypot((x - width) / width, y / height)).coerceIn(0.1f, 1f) * HexagonLight
        if (lit.nextFloat() < 0.05f) canvas.drawPath(hexagon(x, y, side * 0.9f), fill.apply { alpha = 0.14f * reach })
        canvas.drawPath(hexagon(x, y, side * 0.94f), line.apply { alpha = 0.59f * reach })
    }
    return field
}

private fun Path.lineOrMove(i: Int, x: Float, y: Float) = if (i == 0) moveTo(x, y) else lineTo(x, y)
