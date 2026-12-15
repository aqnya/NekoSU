package me.aqnya.nekosu.ui.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.AppearanceSettings
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

@Composable
fun MiuixThemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appearance = AppearanceSettings.get(context)

    // Glass/monet materials are Mochi-only.  The Miuix page keeps just the theme switch so it
    // does not present Material-style controls that have no effect in HyperOS.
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
    }
}
