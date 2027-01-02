// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.nosferatuzodd7.orbislinktv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Lucide icons (ISC; licence in third-party/icons, shown under About > Third-party notices): the path data of each
 * 24×24 outline, drawn with Lucide's 2-unit round stroke. Drawn black: Icon's tint colours them.
 */
object OrbisIcons {
    private const val RING = "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z"
    private const val FRAME = "M3 3h18v18H3Z"

    val Gamepad = lucide(
        "M6 11L10 11 M8 9L8 13 M15 12L15.01 12 M18 10L18.01 10 M17.32 5H6.68a4 4 0 0 0-3.978 3.59c-.006.052-.01.101-.017.152" +
            "C2.604 9.416 2 14.456 2 16a3 3 0 0 0 3 3c1 0 1.5-.5 2-1l1.414-1.414A2 2 0 0 1 9.828 16h4.344a2 2 0 0 1 1.414.586" +
            "L17 18c.5.5 1 1 2 1a3 3 0 0 0 3-3c0-1.545-.604-6.584-.685-7.258-.007-.05-.011-.1-.017-.151A4 4 0 0 0 17.32 5z",
    )
    val Settings = lucide(
        "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 " +
            "2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 " +
            "2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915 " +
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z",
    )
    val Info = lucide("$RING M12 16v-4 M12 8h.01")
    val Refresh = lucide(
        "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8 M21 3v5h-5 M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16 M8 16H3v5",
    )
    val Laptop = lucide(
        "M18 5a2 2 0 0 1 2 2v8.526a2 2 0 0 0 .212.897l1.068 2.127a1 1 0 0 1-.9 1.45H3.62a1 1 0 0 1-.9-1.45l1.068-2.127" +
            "A2 2 0 0 0 4 15.526V7a2 2 0 0 1 2-2z M20.054 15.987H3.946",
    )
    val Tv = lucide("M17 2l-5 5-5-5 M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2Z")
    val Plus = lucide("M5 12h14 M12 5v14")
    val Check = lucide("M20 6 9 17l-5-5")
    val Power = lucide("M12 2v10 M18.4 6.6a9 9 0 1 1-12.79 0")
    val Play = lucide("M6 3l14 9-14 9Z")
    val More = lucide("M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
    val Search = lucide("m21 21-4.34-4.34 M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0Z")
    val Link = lucide(
        "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71 M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
    )

    val LockOpen = lucide("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2Z M7 11V7a5 5 0 0 1 9.9-1")
    val Lock = lucide("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2Z M7 11V7a5 5 0 0 1 10 0v4")
    val Alert = lucide("$RING M12 8v4 M12 16h.01")
    val VolumeOn = lucide(
        "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416" +
            "a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z M16 9a5 5 0 0 1 0 6 M19.364 18.364a9 9 0 0 0 0-12.728",
    )
    val VolumeOff = lucide(
        "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416" +
            "a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z M22 9l-6 6 M16 9l6 6",
    )
    val Move = lucide("M12 2v20 M15 19l-3 3-3-3 M19 9l3 3-3 3 M2 12h20 M5 9l-3 3 3 3 M9 5l3-3 3 3")
    val Scale = lucide("M8 3H5a2 2 0 0 0-2 2v3 M21 8V5a2 2 0 0 0-2-2h-3 M3 16v3a2 2 0 0 0 2 2h3 M16 21h3a2 2 0 0 0 2-2v-3")
    val Reset = lucide("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5")
    val Moon = lucide("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z")
    val Exit = lucide("M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4 M16 17l5-5-5-5 M21 12H9")
    val Stats = lucide("M22 12h-2.48a2 2 0 0 0-1.93 1.46l-2.35 8.36a.25.25 0 0 1-.48 0L9.24 2.18a.25.25 0 0 0-.48 0l-2.35 8.36A2 2 0 0 1 4.49 12H2")
    val Chevron = lucide("m9 18 6-6-6-6")
    val Touchpad = lucide("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2Z M2 14h20 M12 20v-6")
    val PadHome = lucide("$RING M7.5 11.5 12 7.5l4.5 4 M9 12v4.5h6V12") // not Lucide's: a pad's home button, in its style
    val Close = lucide("M18 6 6 18 M6 6l12 12")
    val Newer = lucide("$RING M16 12l-4-4-4 4 M12 16V8")

    // Tactical's, where nothing is round: the same signs in a square.
    private val InfoSquare = lucide("$FRAME M12 16v-4 M12 8h.01", StrokeJoin.Miter)
    private val AlertSquare = lucide("$FRAME M12 8v4 M12 16h.01", StrokeJoin.Miter)
    private val PadHomeSquare = lucide("$FRAME M7.5 11.5 12 7.5l4.5 4 M9 12v4.5h6V12", StrokeJoin.Miter)
    private val NewerSquare = lucide("$FRAME M16 12l-4-4-4 4 M12 16V8", StrokeJoin.Miter)
    private val MoreSquare = lucide("M4.5 11.5h1v1h-1Z M11.5 11.5h1v1h-1Z M18.5 11.5h1v1h-1Z", StrokeJoin.Miter)

    /** [icon] as the theme draws it. */
    @Composable
    @ReadOnlyComposable
    fun themed(icon: ImageVector): ImageVector = if (!square) icon else when {
        icon === Info -> InfoSquare
        icon === Alert -> AlertSquare
        icon === PadHome -> PadHomeSquare
        icon === Newer -> NewerSquare
        icon === More -> MoreSquare
        else -> icon
    }

    private fun lucide(path: String, join: StrokeJoin = StrokeJoin.Round) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(path),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = join,
        )
        .build()
}
