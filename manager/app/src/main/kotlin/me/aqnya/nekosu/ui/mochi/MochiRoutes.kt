package me.aqnya.nekosu.ui.mochi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.ui.AppRoute
import me.aqnya.nekosu.ui.common.RootTabKey
import me.aqnya.nekosu.ui.common.rememberHideKeyboard
import me.aqnya.nekosu.ui.common.rootTabsFor
import me.aqnya.nekosu.ui.viewmodel.AppProfileRouteState
import me.aqnya.nekosu.ui.viewmodel.AppProfileRouteViewModel
import me.aqnya.nekosu.ui.viewmodel.ModuleRepoLookupViewModel
import me.aqnya.nekosu.ui.viewmodel.RepoModuleLookupState
import me.aqnya.nekosu.ui.viewmodel.appViewModel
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
    moduleReloadEvents: Channel<Unit>,
    onOpenGroup: (AppGroup) -> Unit,
    onOpenModule: (RepoModule) -> Unit,
    onOpenRepo: () -> Unit,
    onOpenInstall: () -> Unit,
    onOpenModuleAction: (String) -> Unit,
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
            val uid = AppRoute.AppProfile.argument(route)?.toIntOrNull()
            if (uid == null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
            } else {
                val viewModel =
                    appViewModel<AppProfileRouteViewModel>(key = "app-profile-route-$uid") {
                        AppProfileRouteViewModel(uid)
                    }
                val state by viewModel.state.collectAsState()
                when (val current = state) {
                    is AppProfileRouteState.Found -> {
                        AppProfileScreen(group = current.group, onBack = { navigator.pop() })
                    }

                    is AppProfileRouteState.Missing -> {
                        LaunchedEffect(Unit) { navigator.popTo(0) }
                    }

                    is AppProfileRouteState.Loading -> {}
                }
            }
        }

        AppRoute.ModuleRepo -> {
            ModuleRepoScreen(
                onBack = { navigator.pop() },
                onOpenModule = onOpenModule,
            )
        }

        AppRoute.ModuleRepoDetail -> {
            val moduleId = AppRoute.ModuleRepoDetail.argument(route)
            if (moduleId == null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
            } else {
                val viewModel =
                    appViewModel<ModuleRepoLookupViewModel>(key = "repo-detail-lookup-$moduleId") {
                        ModuleRepoLookupViewModel(it, moduleId)
                    }
                val state by viewModel.state.collectAsState()
                when (val current = state) {
                    is RepoModuleLookupState.Found -> {
                        ModuleRepoDetailScreen(
                            module = current.module,
                            onBack = { navigator.pop() },
                            onOpenInstall = onOpenInstall,
                        )
                    }

                    is RepoModuleLookupState.Missing -> {
                        LaunchedEffect(Unit) { navigator.popTo(0) }
                    }

                    is RepoModuleLookupState.Loading -> {}
                }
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

        AppRoute.ModuleAction -> {
            val moduleId = AppRoute.ModuleAction.argument(route)
            if (moduleId == null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
            } else {
                ModuleActionScreen(
                    moduleId = moduleId,
                    onExit = { navigator.pop() },
                )
            }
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
                moduleReloadEvents = moduleReloadEvents,
                onOpenGroup = onOpenGroup,
                onOpenRepo = onOpenRepo,
                onOpenInstall = onOpenInstall,
                onOpenModuleAction = onOpenModuleAction,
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
    moduleReloadEvents: Channel<Unit>,
    onOpenGroup: (AppGroup) -> Unit,
    onOpenRepo: () -> Unit,
    onOpenInstall: () -> Unit,
    onOpenModuleAction: (String) -> Unit,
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
                    onOpenAction = onOpenModuleAction,
                    reloadEvents = moduleReloadEvents,
                    modifier = Modifier,
                )
            }

            else -> {
                SettingsScreen(onOpenTheme = onOpenTheme, onOpenAbout = onOpenAbout)
            }
        }
    }
}
