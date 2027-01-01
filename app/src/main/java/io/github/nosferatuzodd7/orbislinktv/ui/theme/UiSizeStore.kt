package io.github.nosferatuzodd7.orbislinktv.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The interface size, in the app's private SharedPreferences (not secret, never logged). Unknown values are Medium. */
class UiSizeStore(private val prefs: SharedPreferences) {
    fun load(): UiSize = prefs.getString(KEY, null)?.let { name -> UiSize.entries.firstOrNull { it.name == name } } ?: UiSize.Medium

    fun save(size: UiSize) = prefs.edit { putString(KEY, size.name) }

    companion object {
        private const val KEY = "ui_size"

        fun create(context: Context) = UiSizeStore(context.getSharedPreferences("appearance", Context.MODE_PRIVATE))
    }
}

/** The theme, its scene, accent, backdrop, intensity, Orbit palette, motion, the transfers' look and the sibling app's tip, next to the interface size. Each unknown or missing value is its default. */
class AppearanceStore(private val prefs: SharedPreferences) {
    fun load() = Appearance(
        theme = prefs.getString(THEME, null).let { key -> Theme.entries.firstOrNull { it.key == key } } ?: Theme.Premiere,
        scene = prefs.getBoolean(SCENE, true),
        accent = read(ACCENT, Accent.entries) ?: Accent.Aurora,
        backdrop = read(BACKDROP, Backdrop.entries) ?: Backdrop.Orbit,
        intensity = read(INTENSITY, Intensity.entries) ?: Intensity.Medium,
        orbit = read(ORBIT, OrbitPalette.entries) ?: OrbitPalette.Graphite,
        motion = read(MOTION, Motion.entries) ?: Motion.Video,
        transfer = read(TRANSFER, TransferLook.entries) ?: TransferLook.Letters,
        siblingTip = prefs.getBoolean(SIBLING_TIP, true),
        saveLastScreen = prefs.getBoolean(LAST_SCREEN, true),
    )

    fun save(appearance: Appearance) = prefs.edit {
        putString(THEME, appearance.theme.key)
        putBoolean(SCENE, appearance.scene)
        putString(ACCENT, appearance.accent.name)
        putString(BACKDROP, appearance.backdrop.name)
        putString(INTENSITY, appearance.intensity.name)
        putString(ORBIT, appearance.orbit.name)
        putString(MOTION, appearance.motion.name)
        putString(TRANSFER, appearance.transfer.name)
        putBoolean(SIBLING_TIP, appearance.siblingTip)
        putBoolean(LAST_SCREEN, appearance.saveLastScreen)
    }

    private fun <E : Enum<E>> read(key: String, entries: List<E>) = prefs.getString(key, null)?.let { name -> entries.firstOrNull { it.name == name } }

    companion object {
        private const val THEME = "theme"
        private const val SCENE = "theme_scene"
        private const val ACCENT = "accent"
        private const val BACKDROP = "background"
        private const val INTENSITY = "background_intensity"
        private const val ORBIT = "orbit_palette"
        private const val MOTION = "background_motion"
        private const val TRANSFER = "transfer_look"
        private const val SIBLING_TIP = "show_sibling_tip"
        private const val LAST_SCREEN = "save_last_screen"

        fun create(context: Context) = AppearanceStore(context.getSharedPreferences("appearance", Context.MODE_PRIVATE))
    }
}
