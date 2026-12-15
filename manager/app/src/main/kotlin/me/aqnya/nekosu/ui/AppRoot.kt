package me.aqnya.nekosu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.StateFlow
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.AppearanceSettings
import me.aqnya.nekosu.data.ModuleUpdates
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.NekoStatusRepository
import me.aqnya.nekosu.data.SuProfileStore
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.ui.miuix.MiuixNavHost
import me.aqnya.nekosu.ui.miuix.MiuixRouteGraph
import me.aqnya.nekosu.ui.mochi.MochiRouteGraph
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.rememberMochiNavigator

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
