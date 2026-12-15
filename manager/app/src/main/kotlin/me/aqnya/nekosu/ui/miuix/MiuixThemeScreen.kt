package me.aqnya.nekosu.ui.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.GlassStyle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun MiuixThemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appearance = AppearanceSettings.get(context)
    var confirmGlass by rememberSaveable { mutableStateOf(false) }
    val styles = GlassStyle.entries

    MiuixPage(
        title = stringResource(R.string.settings_theme),
        subtitle = stringResource(R.string.settings_theme_summary),
        onBack = onBack,
    ) {
        item(key = "theme") {
            MiuixSection(title = stringResource(R.string.theme_section_style)) {
                OverlayDropdownPreference(
                    title = stringResource(R.string.theme_ui_title),
                    summary = stringResource(R.string.theme_ui_summary),
                    items =
                        AppTheme.entries.map { theme ->
                            stringResource(
                                when (theme) {
                                    AppTheme.Mochi -> R.string.theme_ui_mochi
                                    AppTheme.Miuix -> R.string.theme_ui_miuix
                                },
                            )
                        },
                    selectedIndex = AppTheme.entries.indexOf(appearance.theme),
                    startAction = { MiuixIconTile(MiuixIcons.Theme) },
                    onSelectedIndexChange = { index -> appearance.updateTheme(AppTheme.entries[index]) },
                )
            }
        }
        item(key = "materials") {
            MiuixSection(
                title = stringResource(R.string.theme_section_materials),
                footer = stringResource(R.string.theme_glass_footer),
            ) {
                SwitchPreference(
                    title = stringResource(R.string.theme_glass),
                    summary = stringResource(R.string.theme_glass_summary),
                    checked = appearance.glass || confirmGlass,
                    startAction = { MiuixIconTile(MiuixIcons.Theme) },
                    onCheckedChange = { on ->
                        if (on) {
                            confirmGlass = true
                        } else {
                            appearance.updateGlass(false)
                        }
                    },
                )
                if (appearance.glass) {
                    OverlayDropdownPreference(
                        title = stringResource(R.string.theme_glass_style),
                        items = styles.map { stringResource(glassStyleLabel(it)) },
                        selectedIndex = styles.indexOf(appearance.glassStyle),
                        startAction = { MiuixIconTile(MiuixIcons.Layers) },
                        onSelectedIndexChange = { appearance.updateGlassStyle(styles[it]) },
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.theme_blur),
                    summary = stringResource(R.string.theme_blur_summary),
                    checked = appearance.blurEffects,
                    startAction = { MiuixIconTile(MiuixIcons.Theme) },
                    onCheckedChange = { appearance.updateBlurEffects(it) },
                )
            }
        }
    }

    MiuixConfirmDialog(
        visible = confirmGlass,
        title = stringResource(R.string.theme_glass_warning_title),
        message = stringResource(R.string.theme_glass_warning_message),
        confirmText = stringResource(R.string.theme_glass_enable),
        onConfirm = {
            appearance.updateGlass(true)
            confirmGlass = false
        },
        onDismissRequest = { confirmGlass = false },
    )
}

private fun glassStyleLabel(style: GlassStyle): Int =
    when (style) {
        GlassStyle.Regular -> R.string.theme_glass_style_regular
        GlassStyle.Thick -> R.string.theme_glass_style_thick
    }
