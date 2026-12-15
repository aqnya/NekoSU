package me.aqnya.nekosu.ui.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.AppearanceSettings
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun MiuixThemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appearance = AppearanceSettings.get(context)

    MiuixPage(
        title = stringResource(R.string.settings_theme),
        subtitle = stringResource(R.string.theme_ui_summary),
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
                    onSelectedIndexChange = { index -> appearance.updateTheme(AppTheme.entries[index]) },
                )
            }
        }
        item(key = "glass") {
            MiuixSection(title = stringResource(R.string.theme_section_materials)) {
                SwitchPreference(
                    title = stringResource(R.string.theme_glass_style),
                    summary = stringResource(R.string.theme_miuix_glass_style_summary),
                    checked = appearance.miuixGlass,
                    onCheckedChange = { appearance.updateMiuixGlass(it) },
                )
            }
        }
    }
}
