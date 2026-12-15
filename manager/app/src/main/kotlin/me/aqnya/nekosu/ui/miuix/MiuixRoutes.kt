package me.aqnya.nekosu.ui.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.ui.AppRoute
import me.aqnya.nekosu.ui.common.rememberHideKeyboard
import ui.feice.mochi.navigation.MochiNavigator

/**
 * The Miuix side of the theme route dispatcher: maps every [AppRoute] to its own Miuix page.
 * None of these pages use the Mochi UI layer, and the Mochi side does not use this one.
 */
@Composable
fun MiuixRouteGraph(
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
                MiuixAppProfileScreen(group = group, onBack = { navigator.pop() })
            }
        }

        AppRoute.ModuleRepo -> {
            MiuixModuleRepoScreen(
                onBack = { navigator.pop() },
                onOpenModule = onOpenModule,
            )
        }

        AppRoute.ModuleRepoDetail -> {
            val module = openedRepoModule
            if (module == null) {
                LaunchedEffect(Unit) { navigator.popTo(0) }
            } else {
                MiuixModuleRepoDetailScreen(
                    module = module,
                    onBack = { navigator.pop() },
                    onOpenInstall = onOpenInstall,
                )
            }
        }

        AppRoute.ModuleInstall -> {
            MiuixModuleInstallScreen(
                onExit = {
                    onModuleReload()
                    navigator.pop()
                },
            )
        }

        AppRoute.Install -> {
            MiuixInitBootInstallScreen(onBack = { navigator.pop() })
        }

        AppRoute.Theme -> {
            MiuixThemeScreen(onBack = { navigator.pop() })
        }

        AppRoute.About -> {
            MiuixAboutScreen(
                onBack = { navigator.pop() },
                onOpenOpenSource = onOpenOpenSource,
            )
        }

        AppRoute.OpenSource -> {
            MiuixOpenSourceScreen(onBack = { navigator.pop() })
        }

        else -> {
            MiuixMainTabs(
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
