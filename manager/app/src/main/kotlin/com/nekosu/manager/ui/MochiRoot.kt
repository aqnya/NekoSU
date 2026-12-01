package com.nekosu.manager.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nekosu.manager.R
import com.nekosu.manager.data.AppGroup
import com.nekosu.manager.data.AppearanceSettings
import com.nekosu.manager.data.ModuleUpdates
import com.nekosu.manager.data.NekoStatus
import com.nekosu.manager.data.NekoStatusRepository
import com.nekosu.manager.data.SuProfileStore
import com.nekosu.manager.data.registry.RepoModule
import com.nekosu.manager.ui.home.HomeScreen
import com.nekosu.manager.ui.install.InitBootInstallScreen
import com.nekosu.manager.ui.module.ModuleInstallScreen
import com.nekosu.manager.ui.module.ModuleRepoDetailScreen
import com.nekosu.manager.ui.module.ModuleRepoScreen
import com.nekosu.manager.ui.module.ModuleScreen
import com.nekosu.manager.ui.profile.AppProfileScreen
import com.nekosu.manager.ui.settings.AboutScreen
import com.nekosu.manager.ui.settings.OpenSourceScreen
import com.nekosu.manager.ui.settings.SettingsScreen
import com.nekosu.manager.ui.settings.ThemeScreen
import com.nekosu.manager.ui.superuser.SuperUserScreen
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.StateFlow
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState

private const val RouteMain = "main"
private const val RouteAppProfile = "su/profile"
private const val RouteModuleRepo = "module/repo"
private const val RouteModuleDetail = "module/repo/detail"
private const val RouteModuleInstall = "module/install"
private const val RouteInstall = "install"
private const val RouteTheme = "settings/theme"
private const val RouteAbout = "settings/about"
private const val RouteOpenSource = "settings/about/open-source"

/** 标签的标识。首页的统计卡按标识跳转，不依赖标签在数组里的下标。 */
enum class RootTabKey {
    Home,
    SuperUser,
    Module,
    Settings,
}

internal data class RootTab(
    val key: RootTabKey,
    /** 标签文字的字符串资源；语言切换后由 `stringResource` 在标签栏里解析。 */
    val labelRes: Int,
    val icon: String,
    val badge: String? = null,
)

/**
 * 未安装时只留首页与设置。
 *
 * 超级用户与模块两页都要靠内核通道/ncore 才有内容：没装时点进去只有空列表和
 * 无意义的数字。用 [NekoStatus.Phase] 而不是缓存里的布尔值判断，这样探测失败
 * （Unknown）也不会误把这两页显示出来。Active/Detached 都是「已安装」，后者只是
 * 内核通道暂未连通，模块与授权记录仍可查看。
 *
 * 角标是真实数量：[grantedCount] 为已授权应用数（[SuProfileStore] 按 uid 存的配置条数，
 * 共享 uid 只算一条），[moduleUpdateCount] 为查到新版本的模块数（[ModuleUpdates]），
 * 而不是装了多少模块 —— 没有更新时不画角标。数量为 0 或未知（null）时也不画；
 * 超过 [MAX_TAB_BADGE] 折成「99+」。[showBadges] 对应设置里的「标签栏角标」开关，
 * 关闭时一律不传角标。
 */
internal fun rootTabsFor(
    phase: NekoStatus.Phase,
    grantedCount: Int? = null,
    moduleUpdateCount: Int? = null,
    showBadges: Boolean = true,
): List<RootTab> {
    val installed = phase == NekoStatus.Phase.Active || phase == NekoStatus.Phase.Detached
    return buildList {
        add(RootTab(RootTabKey.Home, R.string.tab_home, "home"))
        if (installed) {
            add(RootTab(RootTabKey.SuperUser, R.string.superuser, "shield-checkmark", tabBadgeText(grantedCount, showBadges)))
            add(RootTab(RootTabKey.Module, R.string.module, "extension-puzzle", tabBadgeText(moduleUpdateCount, showBadges)))
        }
        add(RootTab(RootTabKey.Settings, R.string.settings, "settings"))
    }
}

/** 角标上限：再多的数量塞进标签胶囊只会挤坏排版，超过就折成「99+」。 */
internal const val MAX_TAB_BADGE = 99

/**
 * 角标文案。数量未知或为 0 时返回 null（不画角标），避免「0」被当成一条待处理事项。
 * 抽成纯函数供 [rootTabsFor] 与单测共用。
 */
internal fun tabBadgeText(
    count: Int?,
    show: Boolean = true,
): String? {
    if (!show) return null
    val value = count?.takeIf { it > 0 } ?: return null
    return if (value > MAX_TAB_BADGE) "$MAX_TAB_BADGE+" else value.toString()
}

/**
 * 根导航：**标签骨架是 `MochiNavHost` 的根页**，二级页推到同一个栈上。
 *
 * 底部标签栏因此交给库按 iOS 的 `hidesBottomBarWhenPushed` 处理：推入新页时整页（连标签栏）
 * 往左退并被新页盖住，二级页里不会再出现标签栏，也不用手动开关它的可见性
 * （`MochiTabScaffold` 里的 `mochiHideWhenCovered` 依赖的正是同一条导航栈）。
 *
 * 标签页自己的状态（滚动位置、选中项）照旧保留：栈顶下面那一页始终组合着，返回时原样回来。
 */
@Composable
fun MochiRoot(statusFlow: StateFlow<NekoStatus> = NekoStatusRepository.state) {
    val navigator = rememberMochiNavigator(root = RouteMain)
    val context = LocalContext.current
    // 标签数量跟着真实安装状态变化；默认取全局仓库，测试可注入固定状态。
    val status by statusFlow.collectAsState()
    // 角标开关与已授权清单也在根节点读：设置里一关，标签栏当帧就少掉角标；
    // 授权/撤销后 SuProfileStore 的状态流推过来，数字跟着变。
    val appearance = AppearanceSettings.get(context)
    remember { SuProfileStore.init(context) }
    val profiles by SuProfileStore.profiles.collectAsState()
    // 模块角标只表示「有几个模块能更新」，不表示装了多少模块；结果由 ModuleUpdates 共享。
    val moduleUpdates by ModuleUpdates.updates.collectAsState()
    // 已安装且角标开着时后台查一次更新，让角标在用户打开模块页之前就有数据；角标关掉
    // 就不为它跑这一轮网络检查（模块页打开时仍会自己刷新）。startOnce 保证一个进程
    // 只发起一次；ncore 暂时不可用时复位，等安装状态或开关再次变化再试。
    LaunchedEffect(status.phase, appearance.tabBadge) {
        if (appearance.tabBadge &&
            (status.phase == NekoStatus.Phase.Active || status.phase == NekoStatus.Phase.Detached)
        ) {
            ModuleUpdates.startOnce()
        }
    }
    val hideKeyboard = rememberHideKeyboard()
    // 二级页的对象（应用组、仓库条目）放在导航栈外面，页面只按路由取值
    var openedGroup by remember { mutableStateOf<AppGroup?>(null) }
    var openedRepoModule by remember { mutableStateOf<RepoModule?>(null) }
    var moduleReloadKey by remember { mutableIntStateOf(0) }

    MochiNavHost(navigator = navigator) { route ->
        // 推入二级页时自动收键盘：从搜索结果点进详情后，输入法还盖着页面的情况
        // 在真机上很常见，详情页的开关/按钮会被挡住。根标签页不动，避免打断搜索。
        LaunchedEffect(route) {
            if (route != RouteMain) hideKeyboard()
        }
        when (route) {
            RouteAppProfile -> {
                val group = openedGroup
                if (group == null) {
                    // 进程被回收后栈里还有这一页但对象没了：退回根页，避免白屏
                    LaunchedEffect(Unit) { navigator.popTo(0) }
                } else {
                    AppProfileScreen(group = group, onBack = { navigator.pop() })
                }
            }

            RouteModuleRepo ->
                ModuleRepoScreen(
                    onBack = { navigator.pop() },
                    onOpenModule = { module ->
                        openedRepoModule = module
                        navigator.push(RouteModuleDetail)
                    },
                )

            RouteModuleDetail -> {
                val module = openedRepoModule
                if (module == null) {
                    LaunchedEffect(Unit) { navigator.popTo(0) }
                } else {
                    ModuleRepoDetailScreen(
                        module = module,
                        onBack = { navigator.pop() },
                        onOpenInstall = { navigator.push(RouteModuleInstall) },
                    )
                }
            }

            RouteModuleInstall ->
                ModuleInstallScreen(
                    onExit = {
                        // 退出安装页后让模块列表重读 /data/adb/modules
                        moduleReloadKey++
                        navigator.pop()
                    },
                )

            RouteInstall -> InitBootInstallScreen(onBack = { navigator.pop() })

            RouteTheme -> ThemeScreen(onBack = { navigator.pop() })

            RouteAbout ->
                AboutScreen(
                    onBack = { navigator.pop() },
                    onOpenOpenSource = { navigator.push(RouteOpenSource) },
                )

            RouteOpenSource -> OpenSourceScreen(onBack = { navigator.pop() })

            else ->
                MainTabs(
                    phase = status.phase,
                    grantedCount = profiles.values.count { it.allowSu },
                    moduleUpdateCount = moduleUpdates.size,
                    showBadges = appearance.tabBadge,
                    moduleReloadKey = moduleReloadKey,
                    onOpenGroup = { group ->
                        openedGroup = group
                        navigator.push(RouteAppProfile)
                    },
                    onOpenRepo = { navigator.push(RouteModuleRepo) },
                    onOpenInstall = { navigator.push(RouteModuleInstall) },
                    onOpenInstaller = { navigator.push(RouteInstall) },
                    onOpenTheme = { navigator.push(RouteTheme) },
                    onOpenAbout = { navigator.push(RouteAbout) },
                )
        }
    }
}

/** 底部标签骨架：已安装四个 Tab，未安装只留首页与设置；角标数字由调用方按真实数据传入。 */
@Composable
private fun MainTabs(
    phase: NekoStatus.Phase,
    grantedCount: Int,
    moduleUpdateCount: Int?,
    showBadges: Boolean,
    moduleReloadKey: Int,
    onOpenGroup: (AppGroup) -> Unit,
    onOpenRepo: () -> Unit,
    onOpenInstall: () -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val tabs =
        remember(phase, grantedCount, moduleUpdateCount, showBadges) {
            rootTabsFor(phase, grantedCount, moduleUpdateCount, showBadges).toImmutableList()
        }
    val tabState = rememberMochiTabScaffoldState(initialIndex = 0)
    var selectedKey by rememberSaveable { mutableStateOf(RootTabKey.Home) }
    // 标签数量变化时按标识重新定位：未安装时停在「设置」，装好后仍是「设置」，
    // 不会因为下标 1 从设置变成超级用户而被悄悄换页；标签变少时也不会越界。
    LaunchedEffect(tabs) {
        val index = tabs.indexOfFirst { it.key == selectedKey }.takeIf { it >= 0 } ?: tabs.lastIndex
        if (tabState.selectedIndex != index) tabState.select(index)
    }
    val functionalTabs = tabs.any { it.key == RootTabKey.SuperUser }
    val items = ArrayList<MochiTabItem>(tabs.size)
    for (tab in tabs) {
        items.add(
            MochiTabItem(label = stringResource(tab.labelRes), badge = tab.badge) { tint ->
                MochiIonicon(tab.icon, tint = tint, size = 22.dp)
            },
        )
    }
    val tabItems = items.toImmutableList()

    MochiTabScaffold(
        items = tabItems,
        state = tabState,
        onSelect = { index -> tabs.getOrNull(index)?.key?.let { selectedKey = it } },
        collapseOnScroll = false,
        behavior = MochiTabBarDefaults.iconOnlyBehavior(selectedLabelOnly = true),
    ) { index ->
        when (tabs.getOrNull(index)?.key) {
            RootTabKey.Home ->
                HomeScreen(
                    functionalTabs = functionalTabs,
                    onOpenInstaller = onOpenInstaller,
                    onOpenTab = { key ->
                        val target = tabs.indexOfFirst { it.key == key }
                        if (target >= 0) {
                            selectedKey = key
                            tabState.select(target)
                        }
                    },
                )
            RootTabKey.SuperUser -> SuperUserScreen(onOpenApp = onOpenGroup)
            RootTabKey.Module ->
                ModuleScreen(
                    onOpenRepo = onOpenRepo,
                    onOpenInstall = onOpenInstall,
                    reloadKey = moduleReloadKey,
                    modifier = Modifier,
                )
            else -> SettingsScreen(onOpenTheme = onOpenTheme, onOpenAbout = onOpenAbout)
        }
    }
}
