package me.aqnya.nekosu.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.GlassStyle
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.MochiTopBarStyle
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.mochiGlassMaterials

/** Applies the theme chosen in settings. Page content is dispatched separately by route. */
@Composable
fun NekoSUTheme(content: @Composable () -> Unit) {
    val theme = AppearanceSettings.get(LocalContext.current).theme
    when (theme) {
        AppTheme.Mochi -> MochiAppTheme(content)
    }
}

/** The Mochi (MD3 Expressive) theme; also used by stand-alone screens that stay Mochi-styled. */
@Composable
fun MochiAppTheme(content: @Composable () -> Unit) {
    val appearance = AppearanceSettings.get(LocalContext.current)
    val glass = appearance.glass
    val style = appearance.glassStyle
    val topBarStyle = appearance.topBarStyle
    val materials = remember(glass, style, topBarStyle) { mochiMaterialsFor(glass, style, topBarStyle) }
    MochiTheme(
        controller = remember { ThemeController(ColorSchemeMode.MonetSystem) },
        materials = materials,
    ) {
        content()
    }
}

internal fun mochiMaterialsFor(
    glass: Boolean,
    style: GlassStyle = GlassStyle.Regular,
    topBarStyle: MochiTopBarStyle = MochiTopBarStyle.Frosted,
): MochiMaterials {
    val scrollEdge = MochiScrollEdge.of(topBarStyle)
    return if (glass) {
        mochiGlassMaterials(glass = style.toMochiGlass(), scrollEdge = scrollEdge)
    } else {
        MochiMaterials(scrollEdge = scrollEdge)
    }
}

internal fun GlassStyle.toMochiGlass(): MochiGlass =
    when (this) {
        GlassStyle.Regular -> MochiGlassDefaults.Regular
        GlassStyle.Frosted -> MochiGlass(style = MochiGlassStyle.Frosted)
        GlassStyle.Thick -> MochiGlassDefaults.Thick
    }
