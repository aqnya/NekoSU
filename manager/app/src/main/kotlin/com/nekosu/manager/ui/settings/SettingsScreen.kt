package com.nekosu.manager.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nekosu.manager.R
import com.nekosu.manager.data.AppLanguage
import com.nekosu.manager.data.AppearanceSettings
import com.nekosu.manager.data.LanguageSettings
import com.nekosu.manager.data.LogAction
import com.nekosu.manager.data.LogExportCoordinator
import com.nekosu.manager.data.LogExportState
import com.nekosu.manager.ui.mochi.KsuSwitchRow
import com.nekosu.manager.ui.mochi.KsuTile
import com.nekosu.manager.ui.mochi.KsuTileColors
import com.nekosu.manager.ui.mochi.MochiCredit
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold

/**
 * 设置：语言、外观（主题、标签栏角标）、内核功能开关、日志与关于。
 *
 * 「语言」写 [LanguageSettings]，本次进程不立即换语言：Toast 提示重启应用后生效，
 * 下次启动时 `attachBaseContext` 才按新偏好套 Configuration；只改本地外观/偏好的开关
 * （主题、角标）由 [AppearanceSettings] 提供，标签栏读同一份状态。
 * 内核开关由 [KernelFeatureSection] 读写内核与落盘；「保存日志 / 发送日志」生成 bugreport
 * （[LogExportCoordinator]）并导出或分享；「关于」进入关于页。原先那些只改本地状态、
 * 没有消费者的占位开关与选择器已移除。
 *
 * 导出状态不在本 Composable 里 remember：Activity 在收集过程中被销毁重建时，
 * 本地协程会连同状态一起被清掉，表现就是「点了没反应、下载目录里没有文件」。
 * 状态机放在应用级单例里，退出应用也照样把文件写完。
 */
@Composable
fun SettingsScreen(
    onOpenTheme: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val exportState = LogExportCoordinator.state
    val appearance = AppearanceSettings.get(context)
    val language = LanguageSettings.get(context)
    // 选项顺序必须和 AppLanguage 的枚举顺序一致（System / Chinese / English）
    val languageOptions =
        persistentListOf(
            stringResource(R.string.language_system),
            stringResource(R.string.language_chinese),
            stringResource(R.string.language_english),
        )

    MochiLazyLargeTitleScaffold(
        title = stringResource(R.string.settings),
        modifier = modifier,
    ) {
        item(key = "general") {
            MochiListSection(header = stringResource(R.string.settings_section_general)) {
                MochiListPickerRow(
                    stringResource(R.string.settings_language),
                    options = languageOptions,
                    selectedIndex = language.language.ordinal,
                    onSelect = { index ->
                        val next = AppLanguage.entries.getOrNull(index)
                        if (next != null && next != language.language) {
                            language.update(next)
                            // 资源按进程启动时的 Configuration 解析，这里不重建界面，
                            // 只提示用户重启应用，下次启动才真正换语言。
                            Toast.makeText(context, R.string.language_restart_required, Toast.LENGTH_SHORT).show()
                        }
                    },
                    leading = { KsuTile("language", KsuTileColors.Teal) },
                )
            }
        }
        item(key = "appearance") {
            MochiListSection {
                MochiListRow(
                    stringResource(R.string.settings_theme),
                    subtitle = stringResource(R.string.settings_theme_summary),
                    leading = { KsuTile("color-palette", KsuTileColors.Indigo) },
                    chevron = true,
                    onClick = onOpenTheme,
                )
                // 角标开关是纯本地外观设置：关掉后 MochiRoot 不再给标签传 badge，
                // 不用重启也不用离开页面。
                KsuSwitchRow(
                    stringResource(R.string.settings_tab_badges),
                    appearance.tabBadge,
                    { appearance.updateTabBadge(it) },
                    icon = "notifications",
                    color = KsuTileColors.Orange,
                    subtitle = stringResource(R.string.settings_tab_badges_summary),
                )
            }
        }
        item(key = "features") {
            MochiListSection {
                // 内核 feature 开关（SELinux 隐藏 / 模块挂载隐藏）由内核上报的状态驱动，
                // 切换时 JNI 同步内核 + 落盘；内核不在线时回退到本地占位开关。
                KernelFeatureSection()
            }
        }
        item(key = "about") {
            MochiListSection {
                MochiListRow(
                    stringResource(R.string.save_log),
                    subtitle = stringResource(R.string.save_log_summary),
                    leading = { KsuTile("save") },
                    onClick = { LogExportCoordinator.start(context, LogAction.Save) },
                )
                MochiListRow(
                    stringResource(R.string.send_log),
                    subtitle = stringResource(R.string.send_log_summary),
                    leading = { KsuTile("share") },
                    onClick = { LogExportCoordinator.start(context, LogAction.Share) },
                )
                MochiListRow(
                    stringResource(R.string.about),
                    subtitle = stringResource(R.string.settings_about_summary),
                    leading = { KsuTile("information-circle", KsuTileColors.Blue) },
                    chevron = true,
                    onClick = onOpenAbout,
                )
            }
        }
        item(key = "credit") { MochiCredit(stringResource(R.string.mochi_credit)) }
    }

    MochiDialog(
        visible = exportState is LogExportState.Collecting || exportState is LogExportState.Saving,
        onDismissRequest = {},
        title =
            stringResource(
                if (exportState is LogExportState.Saving) R.string.log_saving_title else R.string.log_collecting_title,
            ),
        message =
            stringResource(
                if (exportState is LogExportState.Saving) R.string.log_saving_message else R.string.log_collecting_message,
            ),
        icon = { CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp)) },
        actions = persistentListOf(),
    )
    (exportState as? LogExportState.ConfirmPartial)?.let { log ->
        MochiDialog(
            visible = true,
            // 关闭确认框等于放弃这份报告，走 cancelPartial（才允许删缓存文件）
            onDismissRequest = { LogExportCoordinator.cancelPartial() },
            title = stringResource(R.string.log_no_root_title),
            message = stringResource(R.string.log_no_root_message, log.missing),
            icon = { KsuTile("shield", KsuTileColors.Gray) },
            actions =
                persistentListOf(
                    MochiDialogAction(
                        stringResource(android.R.string.cancel),
                        MochiDialogActionRole.Cancel,
                        onClick = { LogExportCoordinator.cancelPartial() },
                    ),
                    MochiDialogAction(
                        stringResource(R.string.log_continue),
                        MochiDialogActionRole.Primary,
                        onClick = { LogExportCoordinator.confirm(context) },
                    ),
                ),
        )
    }
    (exportState as? LogExportState.Notice)?.let { notice ->
        MochiDialog(
            visible = true,
            onDismissRequest = { LogExportCoordinator.dismiss() },
            title = notice.title,
            message = notice.message,
            actions =
                persistentListOf(
                    MochiDialogAction(
                        stringResource(android.R.string.ok),
                        MochiDialogActionRole.Primary,
                        onClick = { LogExportCoordinator.dismiss() },
                    ),
                ),
        )
    }
}
