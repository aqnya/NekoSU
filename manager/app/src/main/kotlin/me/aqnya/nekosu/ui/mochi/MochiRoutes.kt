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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharedFlow
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.InstalledAppsRepository
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.groupApps
import me.aqnya.nekosu.data.registry.ModuleRepoRepository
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
    moduleReloadEvents: SharedFlow<Unit>,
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
            val uid = AppRoute.AppProfile.argument(route)?.toIntOrNull()
            val apps by InstalledAppsRepository.apps.collectAsState()
            val group =
                remember(apps, uid) {
                    uid?.let { target -> apps?.let { list -> groupApps(list).firstOrNull { it.uid == target } } }
                }
            if (group != null) {
                AppProfileScreen(group = group, onBack = { navigator.pop() })
            } else if (apps != null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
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
            val context = LocalContext.current
            val repository = remember(context) { ModuleRepoRepository.get(context) }
            var module by remember(route) { mutableStateOf(moduleId?.let { repository.cachedModule(it) }) }
            var lookupDone by remember(route) { mutableStateOf(module != null) }
            LaunchedEffect(route) {
                if (module == null) {
                    module =
                        try {
                            repository.catalog().modules.firstOrNull { it.id == moduleId }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            null
                        }
                }
                lookupDone = true
            }
            val current = module
            if (current != null) {
                ModuleRepoDetailScreen(
                    module = current,
                    onBack = { navigator.pop() },
                    onOpenInstall = onOpenInstall,
                )
            } else if (lookupDone) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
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
                moduleReloadEvents = moduleReloadEvents,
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
    moduleReloadEvents: SharedFlow<Unit>,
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
