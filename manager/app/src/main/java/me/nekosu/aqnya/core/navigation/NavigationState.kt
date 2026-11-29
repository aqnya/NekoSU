// SPDX-License-Identifier: GPL-3.0-or-later
package me.nekosu.aqnya.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import kotlinx.serialization.serializer

/**
 * Navigation 3 的导航状态：每个顶层标签一条独立返回栈。
 *
 * 切标签只换 `topLevelRoute`，不清空另一条栈，因此各页的滚动位置和页面状态
 * 都能保留（对应 Navigation 2 的 `saveState`/`restoreState`）。返回时先在
 * 当前栈里退一格，退到根再回首页。
 */
@Stable
class NavigationState internal constructor(
    val stacks: Map<AppRoute, NavBackStack<AppRoute>>,
    initialTopLevel: AppRoute = AppRoute.Home,
) {
    var topLevelRoute by mutableStateOf(initialTopLevel)
        private set

    val currentStack: NavBackStack<AppRoute>
        get() = stacks.getValue(topLevelRoute)

    /** 栈顶页面，也就是当前显示的那一页。 */
    val currentRoute: AppRoute?
        get() = currentStack.lastOrNull()

    fun selectTopLevel(route: AppRoute) {
        if (route in stacks && route != topLevelRoute) topLevelRoute = route
    }

    /** 当前页还有得上一步时才由 NavDisplay 消费系统返回，否则交给 Activity 退出。 */
    fun canGoBack(): Boolean = currentStack.size > 1 || topLevelRoute != AppRoute.Home
}

/**
 * `rememberNavBackStack` 的返回类型固定是 `NavBackStack<NavKey>`；这里用
 * `AppRoute` 自己的 sealed 序列化器建栈，整条链路都能保住具体类型。
 */
@Composable
private fun rememberAppBackStack(vararg elements: AppRoute): NavBackStack<AppRoute> =
    rememberSerializable(serializer = NavBackStack.serializer(serializer<AppRoute>())) {
        NavBackStack(*elements)
    }

/** 所有可能的顶层标签，数量固定，避免 showRules 切换时改变 remember 的调用次数。 */
@Composable
fun rememberNavigationState(): NavigationState {
    val home = rememberAppBackStack(AppRoute.Home)
    val apps = rememberAppBackStack(AppRoute.Apps)
    val modules = rememberAppBackStack(AppRoute.Modules)
    val rules = rememberAppBackStack(AppRoute.Rules)
    val settings = rememberAppBackStack(AppRoute.Settings)
    // stacks 每次组合都是新 Map，但里面的返回栈由 rememberSerializable 保持稳定。
    return remember {
        NavigationState(
            mapOf(
                AppRoute.Home to home,
                AppRoute.Apps to apps,
                AppRoute.Modules to modules,
                AppRoute.Rules to rules,
                AppRoute.Settings to settings,
            ),
        )
    }
}

/** 导航事件：只修改状态，不直接碰 UI。 */
class Navigator(
    private val state: NavigationState,
) {
    fun navigate(route: AppRoute) {
        state.currentStack.add(route)
    }

    fun goBack() {
        val stack = state.currentStack
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else if (state.topLevelRoute != AppRoute.Home) {
            state.selectTopLevel(AppRoute.Home)
        }
    }

    fun switchTab(route: AppRoute) = state.selectTopLevel(route)
}
