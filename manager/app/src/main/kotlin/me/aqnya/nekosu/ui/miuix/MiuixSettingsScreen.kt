package me.aqnya.nekosu.ui.miuix

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppLanguage
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.KernelFeature
import me.aqnya.nekosu.data.LanguageSettings
import me.aqnya.nekosu.data.LogAction
import me.aqnya.nekosu.data.LogExportCoordinator
import me.aqnya.nekosu.data.LogExportState
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.NekoStatusRepository
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.FileDownloads
import top.yukonga.miuix.kmp.icon.extended.Hide
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Translate
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun MiuixSettingsScreen(
    onOpenTheme: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val exportState = LogExportCoordinator.state
    val appearance = AppearanceSettings.get(context)
    val language = LanguageSettings.get(context)
    val languageOptions =
        listOf(
            stringResource(R.string.language_system),
            stringResource(R.string.language_chinese),
            stringResource(R.string.language_english),
        )
    val status by NekoStatusRepository.state.collectAsState()

    MiuixPage(title = stringResource(R.string.settings)) {
        item(key = "general") {
            MiuixSection(title = stringResource(R.string.settings_section_general)) {
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_language),
                    items = languageOptions,
                    selectedIndex = language.language.ordinal,
                    startAction = { MiuixIconTile(MiuixIcons.Translate) },
                    onSelectedIndexChange = { index ->
                        val next = AppLanguage.entries.getOrNull(index)
                        if (next != null && next != language.language) {
                            language.update(next)
                            Toast.makeText(context, R.string.language_restart_required, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
        item(key = "appearance") {
            MiuixSection {
                ArrowPreference(
                    title = stringResource(R.string.settings_theme),
                    summary = stringResource(R.string.settings_theme_summary),
                    startAction = { MiuixIconTile(MiuixIcons.Theme) },
                    onClick = onOpenTheme,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_tab_badges),
                    summary = stringResource(R.string.settings_tab_badges_summary),
                    startAction = { MiuixIconTile(MiuixIcons.Notes) },
                    checked = appearance.tabBadge,
                    onCheckedChange = { appearance.updateTabBadge(it) },
                )
            }
        }
        if (status.phase == NekoStatus.Phase.Active) {
            item(key = "features") {
                MiuixKernelFeatureSection()
            }
        }
        item(key = "about") {
            MiuixSection {
                ArrowPreference(
                    title = stringResource(R.string.save_log),
                    summary = stringResource(R.string.save_log_summary),
                    startAction = { MiuixIconTile(MiuixIcons.FileDownloads) },
                    onClick = { LogExportCoordinator.start(context, LogAction.Save) },
                )
                ArrowPreference(
                    title = stringResource(R.string.send_log),
                    summary = stringResource(R.string.send_log_summary),
                    startAction = { MiuixIconTile(MiuixIcons.Share) },
                    onClick = { LogExportCoordinator.start(context, LogAction.Share) },
                )
                ArrowPreference(
                    title = stringResource(R.string.about),
                    summary = stringResource(R.string.settings_about_summary),
                    startAction = { MiuixIconTile(MiuixIcons.Info) },
                    onClick = onOpenAbout,
                )
            }
        }
    }

    if (exportState is LogExportState.Collecting || exportState is LogExportState.Saving) {
        MiuixConfirmDialog(
            visible = true,
            title =
                stringResource(
                    if (exportState is LogExportState.Saving) R.string.log_saving_title else R.string.log_collecting_title,
                ),
            message =
                stringResource(
                    if (exportState is LogExportState.Saving) R.string.log_saving_message else R.string.log_collecting_message,
                ),
            confirmText = stringResource(android.R.string.ok),
            onConfirm = {},
            onDismissRequest = {},
            dismissText = null,
        )
    }
    (exportState as? LogExportState.ConfirmPartial)?.let { log ->
        MiuixConfirmDialog(
            visible = true,
            title = stringResource(R.string.log_no_root_title),
            message = stringResource(R.string.log_no_root_message, log.missing),
            confirmText = stringResource(R.string.log_continue),
            onConfirm = { LogExportCoordinator.confirm(context) },
            dismissText = stringResource(android.R.string.cancel),
            onDismissRequest = { LogExportCoordinator.cancelPartial() },
        )
    }
    (exportState as? LogExportState.Notice)?.let { notice ->
        MiuixConfirmDialog(
            visible = true,
            title = notice.title,
            message = notice.message,
            confirmText = stringResource(android.R.string.ok),
            onConfirm = { LogExportCoordinator.dismiss() },
            onDismissRequest = { LogExportCoordinator.dismiss() },
            dismissText = null,
        )
    }
}

@Composable
private fun MiuixKernelFeatureSection() {
    val scope = rememberCoroutineScope()
    var features by remember { mutableStateOf<List<KernelFeature.Info>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reload() {
        features = withContext(Dispatchers.IO) { KernelFeature.list() }
    }
    LaunchedEffect(Unit) { reload() }

    if (features.isEmpty()) return

    MiuixSection {
        features.forEach { feature ->
            SwitchPreference(
                title = featureLabel(feature),
                summary = featureSummary(feature),
                checked = feature.enabled,
                enabled = !busy,
                startAction = { MiuixIconTile(featureIcon(feature)) },
                onCheckedChange = { checked ->
                    scope.launch {
                        busy = true
                        val ok = withContext(Dispatchers.IO) { KernelFeature.set(feature.id, checked) }
                        busy = false
                        if (ok) reload()
                    }
                },
            )
        }
    }
}

@Composable
private fun featureLabel(feature: KernelFeature.Info): String =
    when (feature.id) {
        KernelFeature.SELINUX_HIDE -> stringResource(R.string.settings_selinux_hide)
        KernelFeature.UMOUNT -> stringResource(R.string.settings_kernel_umount)
        else -> feature.name
    }

@Composable
private fun featureSummary(feature: KernelFeature.Info): String? =
    when (feature.id) {
        KernelFeature.SELINUX_HIDE -> stringResource(R.string.settings_selinux_hide_summary)
        KernelFeature.UMOUNT -> stringResource(R.string.settings_kernel_umount_summary)
        else -> null
    }

private fun featureIcon(feature: KernelFeature.Info) =
    when (feature.id) {
        KernelFeature.SELINUX_HIDE -> MiuixIcons.Hide
        KernelFeature.UMOUNT -> MiuixIcons.Layers
        else -> MiuixIcons.Info
    }
