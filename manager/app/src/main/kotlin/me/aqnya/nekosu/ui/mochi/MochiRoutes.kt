package me.aqnya.nekosu.ui.mochi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.ui.AppRoute
import me.aqnya.nekosu.ui.common.RootTabKey
import me.aqnya.nekosu.ui.common.rememberHideKeyboard
import me.aqnya.nekosu.ui.common.rootTabsFor
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState

@Composable
internal fun MochiRouteGraph(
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
