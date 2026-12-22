package me.aqnya.nekosu.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.GlassStyle
import me.aqnya.nekosu.data.Md3DarkMode
import me.aqnya.nekosu.data.TopBarStyle
import me.aqnya.nekosu.ui.viewmodel.ThemeViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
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

val LocalAppTheme = staticCompositionLocalOf { AppTheme.Mochi }

val LocalMd3SemanticColors = staticCompositionLocalOf { LightSemanticColors }

val LocalMd3IsDark = staticCompositionLocalOf { false }

/** Applies the theme chosen in settings. Page content is dispatched separately by route. */
@Composable
fun NekoSUTheme(content: @Composable () -> Unit) {
    val viewModel = appViewModel<ThemeViewModel> { ThemeViewModel(it) }
    val appearance by viewModel.state.collectAsState()
    CompositionLocalProvider(LocalAppTheme provides appearance.theme) {
        when (appearance.theme) {
            AppTheme.Mochi -> MochiAppTheme(content)
            AppTheme.Material3 -> Md3AppTheme(content)
        }
    }
}

/** The Material Design 3 theme with Material You dynamic color, preset palettes, and AMOLED mode. */
@Composable
fun Md3AppTheme(content: @Composable () -> Unit) {
    val viewModel = appViewModel<ThemeViewModel> { ThemeViewModel(it) }
    val appearance by viewModel.state.collectAsState()
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDark =
        when (appearance.md3DarkMode) {
            Md3DarkMode.System -> systemDark
            Md3DarkMode.Light -> false
            Md3DarkMode.Dark -> true
        }
    val baseScheme =
        when {
            appearance.md3DynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            else -> {
                appearance.md3ColorPreset.colorScheme(isDark)
            }
        }
    val colorScheme = if (isDark && appearance.md3PureBlack) baseScheme.toPureBlack() else baseScheme
    val semanticColors = if (isDark) DarkSemanticColors else LightSemanticColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalMd3SemanticColors provides semanticColors,
        LocalMd3IsDark provides isDark,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = Md3Shapes,
            content = content,
        )
    }
}

/** The Mochi (MD3 Expressive) theme; also used by stand-alone screens that stay Mochi-styled. */
@Composable
fun MochiAppTheme(content: @Composable () -> Unit) {
    val viewModel = appViewModel<ThemeViewModel> { ThemeViewModel(it) }
    val appearance by viewModel.state.collectAsState()
    val materials =
        remember(appearance.glass, appearance.glassStyle, appearance.topBarStyle) {
            mochiMaterialsFor(appearance.glass, appearance.glassStyle, appearance.topBarStyle)
        }
    MochiTheme(
        controller = remember { ThemeController(ColorSchemeMode.MonetSystem) },
        materials = materials,
    ) {
        content()
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

internal fun mochiMaterialsFor(
    glass: Boolean,
    style: GlassStyle = GlassStyle.Regular,
    topBarStyle: TopBarStyle = TopBarStyle.Frosted,
): MochiMaterials {
    val scrollEdge = MochiScrollEdge.of(topBarStyle.toMochiTopBarStyle())
    return if (glass) {
        mochiGlassMaterials(glass = style.toMochiGlass(), scrollEdge = scrollEdge)
    } else {
        MochiMaterials(scrollEdge = scrollEdge)
    }
}

internal fun TopBarStyle.toMochiTopBarStyle(): MochiTopBarStyle =
    when (this) {
        TopBarStyle.Frosted -> MochiTopBarStyle.Frosted
        TopBarStyle.GradientBlur -> MochiTopBarStyle.GradientBlur
        TopBarStyle.SolidFade -> MochiTopBarStyle.SolidFade
        TopBarStyle.TranslucentFade -> MochiTopBarStyle.TranslucentFade
    }

internal fun GlassStyle.toMochiGlass(): MochiGlass =
    when (this) {
        GlassStyle.Regular -> MochiGlassDefaults.Regular
        GlassStyle.Frosted -> MochiGlass(style = MochiGlassStyle.Frosted)
        GlassStyle.Thick -> MochiGlassDefaults.Thick
    }
