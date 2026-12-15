package me.aqnya.nekosu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.StateFlow
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.ModuleUpdates
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.NekoStatusRepository
import me.aqnya.nekosu.data.SuProfileStore
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.ui.home.HomeScreen
import me.aqnya.nekosu.ui.install.InitBootInstallScreen
import me.aqnya.nekosu.ui.miuix.MiuixNavHost
import me.aqnya.nekosu.ui.miuix.MiuixRouteGraph
import me.aqnya.nekosu.ui.module.ModuleInstallScreen
import me.aqnya.nekosu.ui.module.ModuleRepoDetailScreen
import me.aqnya.nekosu.ui.module.ModuleRepoScreen
import me.aqnya.nekosu.ui.module.ModuleScreen
import me.aqnya.nekosu.ui.profile.AppProfileScreen
import me.aqnya.nekosu.ui.settings.AboutScreen
import me.aqnya.nekosu.ui.settings.OpenSourceScreen
import me.aqnya.nekosu.ui.settings.SettingsScreen
import me.aqnya.nekosu.ui.settings.ThemeScreen
import me.aqnya.nekosu.ui.superuser.SuperUserScreen
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState

enum class RootTabKey {
    Home,
    SuperUser,
    Module,
    Settings,
}

internal data class RootTab(
    val key: RootTabKey,
    val labelRes: Int,
    val icon: String,
    val badge: String? = null,
)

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

internal const val MAX_TAB_BADGE = 99

internal fun tabBadgeText(
    count: Int?,
    show: Boolean = true,
): String? {
    if (!show) return null
    val value = count?.takeIf { it > 0 } ?: return null
    return if (value > MAX_TAB_BADGE) "$MAX_TAB_BADGE+" else value.toString()
}

/**
 * App root: owns the navigation stack and dispatches the current route to the page of the
 * selected theme. The route stack lives above the theme switch, so changing the theme in
 * settings re-renders the same route with the other theme's page implementation.
 */
@Composable
fun NekoSUApp(statusFlow: StateFlow<NekoStatus> = NekoStatusRepository.state) {
    val navigator = rememberMochiNavigator(root = AppRoute.Main.key)
    val context = LocalContext.current
    val status by statusFlow.collectAsState()
    val appearance = AppearanceSettings.get(context)
    val profiles by SuProfileStore.profiles.collectAsState()
    val moduleUpdates by ModuleUpdates.updates.collectAsState()

    LaunchedEffect(status.phase, appearance.tabBadge) {
        if (appearance.tabBadge &&
            (status.phase == NekoStatus.Phase.Active || status.phase == NekoStatus.Phase.Detached)
        ) {
            ModuleUpdates.startOnce()
        }
    }

    var openedGroup by remember { mutableStateOf<AppGroup?>(null) }
    var openedRepoModule by remember { mutableStateOf<RepoModule?>(null) }
    var moduleReloadKey by remember { mutableIntStateOf(0) }

    val grantedCount = profiles.values.count { it.allowSu }
    val onOpenGroup: (AppGroup) -> Unit = {
        openedGroup = it
        navigator.push(AppRoute.AppProfile.key)
    }
    val onOpenModule: (RepoModule) -> Unit = {
        openedRepoModule = it
        navigator.push(AppRoute.ModuleRepoDetail.key)
    }
    val onOpenRepo = { navigator.push(AppRoute.ModuleRepo.key) }
    val onOpenInstall = { navigator.push(AppRoute.ModuleInstall.key) }
    val onOpenInstaller = { navigator.push(AppRoute.Install.key) }
    val onOpenTheme = { navigator.push(AppRoute.Theme.key) }
    val onOpenAbout = { navigator.push(AppRoute.About.key) }
    val onOpenOpenSource = { navigator.push(AppRoute.OpenSource.key) }
    val onModuleReload: () -> Unit = { moduleReloadKey++ }

    when (appearance.theme) {
        AppTheme.Mochi -> {
            MochiNavHost(navigator = navigator) { route ->
                MochiRouteGraph(
                    route = route,
                    navigator = navigator,
                    phase = status.phase,
                    grantedCount = grantedCount,
                    moduleUpdateCount = moduleUpdates.size,
                    showBadges = appearance.tabBadge,
                    moduleReloadKey = moduleReloadKey,
                    openedGroup = openedGroup,
                    openedRepoModule = openedRepoModule,
                    onOpenGroup = onOpenGroup,
                    onOpenModule = onOpenModule,
                    onOpenRepo = onOpenRepo,
                    onOpenInstall = onOpenInstall,
                    onOpenInstaller = onOpenInstaller,
                    onOpenTheme = onOpenTheme,
                    onOpenAbout = onOpenAbout,
                    onOpenOpenSource = onOpenOpenSource,
                    onModuleReload = onModuleReload,
                )
            }
        }

        AppTheme.Miuix -> {
            MiuixNavHost(navigator = navigator) { route ->
                MiuixRouteGraph(
                    route = route,
                    navigator = navigator,
                    phase = status.phase,
                    grantedCount = grantedCount,
                    moduleUpdateCount = moduleUpdates.size,
                    showBadges = appearance.tabBadge,
                    moduleReloadKey = moduleReloadKey,
                    openedGroup = openedGroup,
                    openedRepoModule = openedRepoModule,
                    onOpenGroup = onOpenGroup,
                    onOpenModule = onOpenModule,
                    onOpenRepo = onOpenRepo,
                    onOpenInstall = onOpenInstall,
                    onOpenInstaller = onOpenInstaller,
                    onOpenTheme = onOpenTheme,
                    onOpenAbout = onOpenAbout,
                    onOpenOpenSource = onOpenOpenSource,
                    onModuleReload = onModuleReload,
                )
            }
        }
    }
}

@Composable
private fun MochiRouteGraph(
    route: String,
    navigator: MochiNavigator,
    phase: NekoStatus.Phase,
    grantedCount: Int,
    moduleUpdateCount: Int?,
    showBadges: Boolean,
    moduleReloadKey: Int,
    openedGroup: AppGroup?,
    openedRepoModule: RepoModule?,
    onOpenGroup: (AppGroup) -> Unit,
    onOpenModule: (RepoModule) -> Unit,
    onOpenRepo: () -> Unit,
    onOpenInstall: () -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenOpenSource: () -> Unit,
    onModuleReload: () -> Unit,
) {
    val hideKeyboard = rememberHideKeyboard()
    LaunchedEffect(route) {
        if (AppRoute.fromKey(route) != AppRoute.Main) hideKeyboard()
    }
    when (AppRoute.fromKey(route)) {
        AppRoute.AppProfile -> {
            val group = openedGroup
            if (group == null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
            } else {
                AppProfileScreen(group = group, onBack = { navigator.pop() })
            }
        }

        AppRoute.ModuleRepo -> {
            ModuleRepoScreen(
                onBack = { navigator.pop() },
                onOpenModule = onOpenModule,
            )
        }

        AppRoute.ModuleRepoDetail -> {
            val module = openedRepoModule
            if (module == null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
            } else {
                ModuleRepoDetailScreen(
                    module = module,
                    onBack = { navigator.pop() },
                    onOpenInstall = onOpenInstall,
                )
            }
        }

        AppRoute.ModuleInstall -> {
            ModuleInstallScreen(
                onExit = {
                    onModuleReload()
                    navigator.pop()
                },
            )
        }

        AppRoute.Install -> {
            InitBootInstallScreen(onBack = { navigator.pop() })
        }

        AppRoute.Theme -> {
            ThemeScreen(onBack = { navigator.pop() })
        }

        AppRoute.About -> {
            AboutScreen(
                onBack = { navigator.pop() },
                onOpenOpenSource = onOpenOpenSource,
            )
        }

        AppRoute.OpenSource -> {
            OpenSourceScreen(onBack = { navigator.pop() })
        }

        else -> {
            MochiMainTabs(
                phase = phase,
                grantedCount = grantedCount,
                moduleUpdateCount = moduleUpdateCount,
                showBadges = showBadges,
                moduleReloadKey = moduleReloadKey,
                onOpenGroup = onOpenGroup,
                onOpenRepo = onOpenRepo,
                onOpenInstall = onOpenInstall,
                onOpenInstaller = onOpenInstaller,
                onOpenTheme = onOpenTheme,
                onOpenAbout = onOpenAbout,
            )
        }
    }
}

@Composable
private fun MochiMainTabs(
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
            RootTabKey.Home -> {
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
            }

            RootTabKey.SuperUser -> {
                SuperUserScreen(onOpenApp = onOpenGroup)
            }

            RootTabKey.Module -> {
                ModuleScreen(
                    onOpenRepo = onOpenRepo,
                    onOpenInstall = onOpenInstall,
                    reloadKey = moduleReloadKey,
                    modifier = Modifier,
                )
            }

            else -> {
                SettingsScreen(onOpenTheme = onOpenTheme, onOpenAbout = onOpenAbout)
            }
        }
    }
}
