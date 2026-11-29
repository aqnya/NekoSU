// SPDX-License-Identifier: GPL-3.0-or-later
package me.nekosu.aqnya.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import me.nekosu.aqnya.core.model.InstallStrategy
import me.nekosu.aqnya.core.model.InstallTarget

/**
 * Navigation 3 的类型安全路由。
 *
 * 每个目的地都是可序列化的 [NavKey]：`rememberNavBackStack` 据此在配置变更与
 * 进程重建后恢复返回栈。带参数的页面直接把参数放进 key，不再靠字符串拼接和
 * `navArgument` 在运行时解析。
 */
@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Home : AppRoute

    @Serializable
    data object Apps : AppRoute

    @Serializable
    data object Modules : AppRoute

    @Serializable
    data object Rules : AppRoute

    @Serializable
    data object Settings : AppRoute

    @Serializable
    data object SettingsAppearance : AppRoute

    @Serializable
    data object SettingsFeatures : AppRoute

    @Serializable
    data object SettingsTools : AppRoute

    @Serializable
    data object SettingsLanguage : AppRoute

    @Serializable
    data object About : AppRoute

    @Serializable
    data object OpenSource : AppRoute

    @Serializable
    data object ChooseInstall : AppRoute

    @Serializable
    data class Install(
        val target: InstallTarget,
        val strategy: InstallStrategy,
    ) : AppRoute

    @Serializable
    data class AppDetail(
        val packageName: String,
    ) : AppRoute

    companion object {
        fun appDetail(packageName: String): AppRoute = AppDetail(packageName)

        fun install(
            target: InstallTarget,
            strategy: InstallStrategy,
        ): AppRoute = Install(target, strategy)
    }
}
