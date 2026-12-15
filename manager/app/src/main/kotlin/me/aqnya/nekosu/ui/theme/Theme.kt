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
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.mochiGlassMaterials
import top.yukonga.miuix.kmp.theme.ColorSchemeMode as MiuixColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeController as MiuixThemeController

/** Applies the theme chosen in settings. Page content is dispatched separately by route. */
@Composable
fun NekoSUTheme(content: @Composable () -> Unit) {
    val theme = AppearanceSettings.get(LocalContext.current).theme
    when (theme) {
        AppTheme.Mochi -> MochiAppTheme(content)
        AppTheme.Miuix -> MiuixAppTheme(content)
    }
}

/** The Mochi (MD3 Expressive) theme; also used by stand-alone screens that stay Mochi-styled. */
@Composable
fun MochiAppTheme(content: @Composable () -> Unit) {
    val appearance = AppearanceSettings.get(LocalContext.current)
    val glass = appearance.glass
    val style = appearance.glassStyle
    val blurEffects = appearance.blurEffects
    val materials = remember(glass, style, blurEffects) { mochiMaterialsFor(glass, style, blurEffects) }
    MochiTheme(
        controller = remember { ThemeController(ColorSchemeMode.MonetSystem) },
        materials = materials,
    ) {
        content()
    }
}

/**
 * The Miuix (HyperOS) theme.  It deliberately uses Miuix's own light/dark palette and the
 * classic MIUIX color spec rather than Material You monet colors: monet would pull the
 * Manager back towards Material 3 and lose the white cards on the grey MIUIX background.
 */
@Composable
fun MiuixAppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val darkTheme = isSystemInDarkTheme()
    val controller =
        remember(darkTheme) {
            MiuixThemeController(
                colorSchemeMode = MiuixColorSchemeMode.System,
                isDark = darkTheme,
                colorSpec = ThemeColorSpec.Spec2021,
            )
        }
    MiuixTheme(controller = controller) {
        LaunchedEffect(darkTheme) {
            val window = (context as? Activity)?.window ?: return@LaunchedEffect
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
        content()
    }
}

internal fun mochiMaterialsFor(
    glass: Boolean,
    style: GlassStyle = GlassStyle.Regular,
    blurEffects: Boolean = true,
): MochiMaterials {
    val scrollEdge = if (blurEffects) MochiScrollEdge.Default else null
    return if (glass) {
        mochiGlassMaterials(glass = style.toMochiGlass(), scrollEdge = scrollEdge)
    } else {
        MochiMaterials(scrollEdge = scrollEdge)
    }
}

internal fun GlassStyle.toMochiGlass(): MochiGlass =
    when (this) {
        GlassStyle.Regular -> MochiGlassDefaults.Regular
        GlassStyle.Thick -> MochiGlassDefaults.Thick
    }
