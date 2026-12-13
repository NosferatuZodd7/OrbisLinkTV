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
