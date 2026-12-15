package me.aqnya.nekosu.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ui.feice.mochi.theme.MochiTopBarStyle

enum class GlassStyle {
    Regular,
    Frosted,
    Thick,
    ;

    companion object {
        fun from(raw: String?): GlassStyle = entries.firstOrNull { it.name == raw } ?: Regular
    }
}

/** The app-wide visual theme; screens are dispatched to a theme-specific page implementation. */
enum class AppTheme {
    Mochi,
    ;

    companion object {
        fun from(raw: String?): AppTheme = entries.firstOrNull { it.name == raw } ?: Mochi
    }
}

class AppearanceSettings private constructor(
    private val prefs: SharedPreferences,
) {
    var theme by mutableStateOf(AppTheme.from(prefs.getString(KEY_THEME, null)))
        private set

    var glass by mutableStateOf(prefs.getBoolean(KEY_GLASS, false))
        private set

    var glassStyle by mutableStateOf(GlassStyle.from(prefs.getString(KEY_GLASS_STYLE, null)))
        private set

    var topBarStyle by mutableStateOf(
        MochiTopBarStyle.entries.firstOrNull { it.name == prefs.getString(KEY_TOP_BAR_STYLE, null) }
            ?: if (prefs.getBoolean(KEY_BLUR, true)) MochiTopBarStyle.Frosted else MochiTopBarStyle.SolidFade,
    )
        private set

    var tabBadge by mutableStateOf(prefs.getBoolean(KEY_TAB_BADGE, true))
        private set

    fun updateTheme(value: AppTheme) {
        theme = value
        prefs.edit().putString(KEY_THEME, value.name).apply()
    }

    fun updateGlass(value: Boolean) {
        glass = value
        prefs.edit().putBoolean(KEY_GLASS, value).apply()
    }

    fun updateGlassStyle(value: GlassStyle) {
        glassStyle = value
        prefs.edit().putString(KEY_GLASS_STYLE, value.name).apply()
    }

    fun updateTopBarStyle(value: MochiTopBarStyle) {
        topBarStyle = value
        prefs.edit().putString(KEY_TOP_BAR_STYLE, value.name).apply()
    }

    fun updateTabBadge(value: Boolean) {
        tabBadge = value
        prefs.edit().putBoolean(KEY_TAB_BADGE, value).apply()
    }

    companion object {
        private const val PREFS = "settings"
        private const val KEY_THEME = "app_theme"
        private const val KEY_GLASS = "mochi_glass"
        private const val KEY_GLASS_STYLE = "mochi_glass_style"
        private const val KEY_BLUR = "mochi_blur"
        private const val KEY_TOP_BAR_STYLE = "mochi_top_bar_style"
        private const val KEY_TAB_BADGE = "mochi_tab_badge"

        @Volatile
        private var instance: AppearanceSettings? = null

        fun get(context: Context): AppearanceSettings =
            instance ?: synchronized(this) {
                instance ?: AppearanceSettings(
                    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                ).also { instance = it }
            }

        internal fun resetForTests() {
            instance = null
        }
    }
}
