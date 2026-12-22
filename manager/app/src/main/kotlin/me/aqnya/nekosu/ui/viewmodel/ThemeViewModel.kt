package me.aqnya.nekosu.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.AppearanceState
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.GlassStyle
import me.aqnya.nekosu.data.TopBarStyle

class ThemeViewModel(
    context: Context,
) : ViewModel() {
    private val settings = AppearanceSettings.get(context.applicationContext)
    val state: StateFlow<AppearanceState> = settings.state

    fun setTheme(theme: AppTheme) {
        settings.updateTheme(theme)
    }

    fun setGlass(enabled: Boolean) {
        settings.updateGlass(enabled)
    }

    fun setGlassStyle(style: GlassStyle) {
        settings.updateGlassStyle(style)
    }

    fun setTopBarStyle(style: TopBarStyle) {
        settings.updateTopBarStyle(style)
    }
}
