package me.aqnya.nekosu.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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
    Material3,
    ;

    companion object {
        fun from(raw: String?): AppTheme = entries.firstOrNull { it.name == raw } ?: Mochi
    }
}

/** Dark-mode policy for the Material 3 theme. */
enum class Md3DarkMode {
    System,
    Light,
    Dark,
    ;

    companion object {
        fun from(raw: String?): Md3DarkMode = entries.firstOrNull { it.name == raw } ?: System
    }
}

/** Fallback tonal seed color presets for the Material 3 theme when dynamic color is disabled. */
enum class Md3ColorPreset {
    Ocean,
    Sakura,
    Forest,
    Lavender,
    Amber,
    ;

    companion object {
        fun from(raw: String?): Md3ColorPreset = entries.firstOrNull { it.name == raw } ?: Ocean
    }
}

/** Data-layer representation of the top bar material; mapped to the UI toolkit in the UI layer. */
enum class TopBarStyle {
    Frosted,
    GradientBlur,
    SolidFade,
    TranslucentFade,
    ;

    companion object {
        fun from(raw: String?): TopBarStyle? = entries.firstOrNull { it.name == raw }
    }
}

data class AppearanceState(
    val theme: AppTheme = AppTheme.Mochi,
    val glass: Boolean = false,
    val glassStyle: GlassStyle = GlassStyle.Regular,
    val topBarStyle: TopBarStyle = TopBarStyle.Frosted,
    val tabBadge: Boolean = true,
    val md3DarkMode: Md3DarkMode = Md3DarkMode.System,
    val md3DynamicColor: Boolean = true,
    val md3PureBlack: Boolean = false,
    val md3ColorPreset: Md3ColorPreset = Md3ColorPreset.Ocean,
)

/**
 * Appearance preferences backed by [SharedPreferences]. Exposes a [StateFlow] so the UI layer can
 * observe changes without the data layer depending on Compose runtime APIs.
 */
class AppearanceSettings private constructor(
    private val prefs: SharedPreferences,
) {
    private val _state = MutableStateFlow(readState(prefs))
    val state: StateFlow<AppearanceState> = _state.asStateFlow()

    val theme: AppTheme get() = _state.value.theme
    val glass: Boolean get() = _state.value.glass
    val glassStyle: GlassStyle get() = _state.value.glassStyle
    val topBarStyle: TopBarStyle get() = _state.value.topBarStyle
    val tabBadge: Boolean get() = _state.value.tabBadge
    val md3DarkMode: Md3DarkMode get() = _state.value.md3DarkMode
    val md3DynamicColor: Boolean get() = _state.value.md3DynamicColor
    val md3PureBlack: Boolean get() = _state.value.md3PureBlack
    val md3ColorPreset: Md3ColorPreset get() = _state.value.md3ColorPreset

    fun updateTheme(value: AppTheme) {
        prefs.edit().putString(KEY_THEME, value.name).apply()
        _state.update { it.copy(theme = value) }
    }

    fun updateGlass(value: Boolean) {
        prefs.edit().putBoolean(KEY_GLASS, value).apply()
        _state.update { it.copy(glass = value) }
    }

    fun updateGlassStyle(value: GlassStyle) {
        prefs.edit().putString(KEY_GLASS_STYLE, value.name).apply()
        _state.update { it.copy(glassStyle = value) }
    }

    fun updateTopBarStyle(value: TopBarStyle) {
        prefs.edit().putString(KEY_TOP_BAR_STYLE, value.name).apply()
        _state.update { it.copy(topBarStyle = value) }
    }

    fun updateTabBadge(value: Boolean) {
        prefs.edit().putBoolean(KEY_TAB_BADGE, value).apply()
        _state.update { it.copy(tabBadge = value) }
    }

    fun updateMd3DarkMode(value: Md3DarkMode) {
        prefs.edit().putString(KEY_MD3_DARK_MODE, value.name).apply()
        _state.update { it.copy(md3DarkMode = value) }
    }

    fun updateMd3DynamicColor(value: Boolean) {
        prefs.edit().putBoolean(KEY_MD3_DYNAMIC_COLOR, value).apply()
        _state.update { it.copy(md3DynamicColor = value) }
    }

    fun updateMd3PureBlack(value: Boolean) {
        prefs.edit().putBoolean(KEY_MD3_PURE_BLACK, value).apply()
        _state.update { it.copy(md3PureBlack = value) }
    }

    fun updateMd3ColorPreset(value: Md3ColorPreset) {
        prefs.edit().putString(KEY_MD3_COLOR_PRESET, value.name).apply()
        _state.update { it.copy(md3ColorPreset = value) }
    }

    companion object {
        private const val PREFS = "settings"
        private const val KEY_THEME = "app_theme"
        private const val KEY_GLASS = "mochi_glass"
        private const val KEY_GLASS_STYLE = "mochi_glass_style"
        private const val KEY_BLUR = "mochi_blur"
        private const val KEY_TOP_BAR_STYLE = "mochi_top_bar_style"
        private const val KEY_TAB_BADGE = "mochi_tab_badge"
        private const val KEY_MD3_DARK_MODE = "md3_dark_mode"
        private const val KEY_MD3_DYNAMIC_COLOR = "md3_dynamic_color"
        private const val KEY_MD3_PURE_BLACK = "md3_pure_black"
        private const val KEY_MD3_COLOR_PRESET = "md3_color_preset"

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

        private fun readState(prefs: SharedPreferences): AppearanceState =
            AppearanceState(
                theme = AppTheme.from(prefs.getString(KEY_THEME, null)),
                glass = prefs.getBoolean(KEY_GLASS, false),
                glassStyle = GlassStyle.from(prefs.getString(KEY_GLASS_STYLE, null)),
                topBarStyle =
                    TopBarStyle.from(prefs.getString(KEY_TOP_BAR_STYLE, null))
                        ?: if (prefs.getBoolean(KEY_BLUR, true)) TopBarStyle.Frosted else TopBarStyle.SolidFade,
                tabBadge = prefs.getBoolean(KEY_TAB_BADGE, true),
                md3DarkMode = Md3DarkMode.from(prefs.getString(KEY_MD3_DARK_MODE, null)),
                md3DynamicColor = prefs.getBoolean(KEY_MD3_DYNAMIC_COLOR, true),
                md3PureBlack = prefs.getBoolean(KEY_MD3_PURE_BLACK, false),
                md3ColorPreset = Md3ColorPreset.from(prefs.getString(KEY_MD3_COLOR_PRESET, null)),
            )
    }
}
