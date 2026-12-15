package me.aqnya.nekosu.ui.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.ui.common.RootTab
import me.aqnya.nekosu.ui.common.RootTabKey
import me.aqnya.nekosu.ui.common.rootTabsFor
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Settings

internal fun rootTabIcon(key: RootTabKey): ImageVector =
    when (key) {
        RootTabKey.Home -> MiuixIcons.Home
        RootTabKey.SuperUser -> MiuixIcons.Lock
        RootTabKey.Module -> MiuixIcons.Folder
        RootTabKey.Settings -> MiuixIcons.Settings
    }

@Composable
fun MiuixMainTabs(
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
            rootTabsFor(phase, grantedCount, moduleUpdateCount, showBadges)
        }
    var selectedKey by rememberSaveable { mutableStateOf(RootTabKey.Home) }
    val selected = tabs.firstOrNull { it.key == selectedKey } ?: tabs.last()
    LaunchedEffect(tabs) {
        if (tabs.none { it.key == selectedKey }) selectedKey = tabs.last().key
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab: RootTab ->
                    NavigationBarItem(
                        selected = tab.key == selected.key,
                        onClick = { selectedKey = tab.key },
                        icon = rootTabIcon(tab.key),
                        label = stringResource(tab.labelRes),
                        badge =
                            tab.badge?.let { badge ->
                                {
                                    Badge {
                                        Text(badge)
                                    }
                                }
                            },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            when (selected.key) {
                RootTabKey.Home -> {
                    MiuixHomeScreen(
                        functionalTabs = tabs.any { it.key == RootTabKey.SuperUser },
                        onOpenInstaller = onOpenInstaller,
                        onOpenTab = { key ->
                            if (tabs.any { it.key == key }) selectedKey = key
                        },
                    )
                }

                RootTabKey.SuperUser -> {
                    MiuixSuperUserScreen(onOpenApp = onOpenGroup)
                }

                RootTabKey.Module -> {
                    MiuixModuleScreen(
                        onOpenRepo = onOpenRepo,
                        onOpenInstall = onOpenInstall,
                        reloadKey = moduleReloadKey,
                    )
                }

                RootTabKey.Settings -> {
                    MiuixSettingsScreen(onOpenTheme = onOpenTheme, onOpenAbout = onOpenAbout)
                }
            }
        }
    }
}
