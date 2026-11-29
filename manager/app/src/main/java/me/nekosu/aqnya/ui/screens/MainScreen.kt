// SPDX-License-Identifier: GPL-3.0-or-later
package me.nekosu.aqnya.ui.screens

import android.app.Application
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import me.nekosu.aqnya.core.navigation.AppRoute
import me.nekosu.aqnya.core.navigation.Navigator
import me.nekosu.aqnya.core.navigation.rememberNavigationState
import me.nekosu.aqnya.data.prefs.AppPreferences
import me.nekosu.aqnya.feature.home.presentation.HomeViewModel
import me.nekosu.aqnya.feature.home.presentation.HomeViewModelFactory
import me.nekosu.aqnya.feature.home.ui.HomeScreen
import me.nekosu.aqnya.ui.animation.PageTransitions
import me.nekosu.aqnya.ui.navigation.BottomNavItem
import me.nekosu.aqnya.ui.navigation.GlassBottomBarContentPadding
import me.nekosu.aqnya.ui.navigation.GlassBottomBarHorizontalPadding
import me.nekosu.aqnya.ui.navigation.GlassBottomBarVerticalPadding
import me.nekosu.aqnya.ui.navigation.GlassBottomNavigationBar
import me.nekosu.aqnya.ui.navigation.LocalBottomBarClearance
import me.nekosu.aqnya.ui.navigation.NormalBottomNavigationBar
import me.nekosu.aqnya.ui.navigation.StandardBottomBarContentPadding
import me.nekosu.aqnya.ui.permission.AppPermission
import me.nekosu.aqnya.ui.permission.MiuiPermissionUtils
import me.nekosu.aqnya.ui.permission.rememberPermissionState
import me.nekosu.aqnya.ui.screens.install.ChooseInstallScreen
import me.nekosu.aqnya.ui.screens.install.InstallScreen
import me.nekosu.aqnya.ui.screens.modules.ModuleScreen
import me.nekosu.aqnya.ui.screens.settings.AppearanceSettingsScreen
import me.nekosu.aqnya.ui.screens.settings.FeatureSettingsScreen
import me.nekosu.aqnya.ui.screens.settings.LanguageSettingsScreen
import me.nekosu.aqnya.ui.screens.settings.SettingsScreen
import me.nekosu.aqnya.ui.screens.settings.ToolsSettingsScreen
import me.nekosu.aqnya.ui.screens.settings.enums.NavBarStyle

// Flutter's tab switcher cross-fades the page content over 70 ms. Routes that
// leave the tab set use the same Cupertino-style slide as pushed pages.
private const val TabFadeMillis = 70

// Scene 只暴露装饰后的 NavEntry：`key` 是 private，`contentKey` 默认是
// "$key:${key::class}" 这个字符串。因此顶层标签的根页用 metadata 自报层级，
// 转场里据此区分「标签互切」和「推入/弹出二级页」。
private const val TopLevelRouteKey = "me.nekosu.aqnya.topLevelRoute"
private val TopLevelRouteMetadata: Map<String, Any> = mapOf(TopLevelRouteKey to true)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    // Navigation 3: 每个顶层标签一条返回栈，切标签不清空对方栈。
    val navigationState = rememberNavigationState()
    val navigator = remember { Navigator(navigationState) }
    val context = LocalContext.current
    val onBackPressedDispatcher =
        androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    val navBarStyleValue by AppPreferences.navBarStyleFlow(context).collectAsState(
        initial = AppPreferences.navBarStyle(context),
    )
    val navBarStyle = NavBarStyle.fromValue(navBarStyleValue)
    val glassStyle = navBarStyle == NavBarStyle.GLASS
    val bottomBarClearance =
        if (navBarStyle == NavBarStyle.STANDARD) {
            StandardBottomBarContentPadding
        } else {
            GlassBottomBarContentPadding
        }

    val homeViewModel: HomeViewModel =
        viewModel(
            factory = HomeViewModelFactory(context.applicationContext as Application),
        )
    // AppList 与 AppDetail 共享同一个实例：详情页保存配置后列表立刻刷新，
    // 不再依赖 Navigation 2 的 previousBackStackEntry 传结果。
    val appViewModel: AppViewModel =
        viewModel(
            factory = AppViewModelFactory(context.applicationContext),
        )
    val showRules by AppPreferences.showRulesFlow(context).collectAsState(initial = false)
    val navItems = remember(showRules) { BottomNavItem.items(showRules) }
    val topLevelRoutes = remember(navItems) { navItems.map { it.key }.toSet() }

    val miuiAppsPermState = rememberPermissionState(AppPermission.MIUI_GET_INSTALLED_APPS)

    val currentRoute = navigationState.currentRoute
    val showBottomBar = currentRoute in topLevelRoutes
    val selectedIndex = navItems.indexOfFirst { it.key == currentRoute }.coerceAtLeast(0)

    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.Home) {
            delay(300)
            homeViewModel.refresh()
        }
    }

    LaunchedEffect(Unit) {
        if (MiuiPermissionUtils.isSupportedOnThisDevice(context) &&
            !MiuiPermissionUtils.isGranted(context)
        ) {
            miuiAppsPermState.launchRequest()
        }
    }

    val onTabClick: (Int) -> Unit = { index ->
        navItems.getOrNull(index)?.key?.let { navigator.switchTab(it) }
    }
    val onBack: () -> Unit = {
        if (navigationState.canGoBack()) {
            navigator.goBack()
        } else if (onBackPressedDispatcher != null) {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    val navEntryProvider =
        entryProvider<AppRoute> {
            entry<AppRoute.Home>(metadata = TopLevelRouteMetadata) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onInstallClick = { navigator.navigate(AppRoute.ChooseInstall) },
                    onAboutClick = { navigator.navigate(AppRoute.About) },
                )
            }

            entry<AppRoute.Apps>(metadata = TopLevelRouteMetadata) {
                AppListScreen(
                    appViewModel = appViewModel,
                    onOpenApp = { pkg -> navigator.navigate(AppRoute.AppDetail(pkg)) },
                    extraBottomPadding = bottomBarClearance,
                )
            }

            entry<AppRoute.Modules>(metadata = TopLevelRouteMetadata) {
                ModuleScreen()
            }

            // showRules 关闭时底栏不显示它，但栈里仍可能留着旧页面。
            entry<AppRoute.Rules>(metadata = TopLevelRouteMetadata) {
                Box(Modifier.fillMaxSize())
            }

            entry<AppRoute.Settings>(metadata = TopLevelRouteMetadata) {
                SettingsScreen(onNavigate = { navigator.navigate(it) })
            }

            entry<AppRoute.SettingsAppearance> {
                AppearanceSettingsScreen(onBack = onBack)
            }

            entry<AppRoute.SettingsFeatures> {
                FeatureSettingsScreen(onBack = onBack)
            }

            entry<AppRoute.SettingsTools> {
                ToolsSettingsScreen(onBack = onBack)
            }

            entry<AppRoute.SettingsLanguage> {
                LanguageSettingsScreen(onBack = onBack)
            }

            entry<AppRoute.About> {
                AboutScreen(
                    onBack = onBack,
                    onOpenSource = { navigator.navigate(AppRoute.OpenSource) },
                )
            }

            entry<AppRoute.OpenSource> {
                OpenSourceScreen(onBack = onBack)
            }

            entry<AppRoute.ChooseInstall> {
                ChooseInstallScreen(
                    onBack = onBack,
                    onInstall = { target, strategy ->
                        navigator.navigate(AppRoute.Install(target, strategy))
                    },
                )
            }

            entry<AppRoute.Install> { key ->
                InstallScreen(
                    onBack = onBack,
                    target = key.target,
                    strategy = key.strategy,
                )
            }

            entry<AppRoute.AppDetail> { key ->
                val app = appViewModel.allApps.find { it.packageName == key.packageName }
                if (app != null) {
                    AppDetailScreen(
                        app = app,
                        config = appViewModel.appConfigs[key.packageName],
                        onSave = { appViewModel.setAppConfig(app, it) },
                        onBack = onBack,
                    )
                } else {
                    LaunchedEffect(key.packageName) {
                        appViewModel.loadApps()
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingState()
                    }
                }
            }
        }

    val entries =
        rememberDecoratedNavEntries(
            backStack = navigationState.currentStack,
            entryDecorators =
                listOf(
                    rememberSaveableStateHolderNavEntryDecorator<AppRoute>(),
                    rememberViewModelStoreNavEntryDecorator<AppRoute>(),
                ),
            entryProvider = navEntryProvider,
        )

    val hazeState = rememberHazeState()
    val backdrop = rememberLayerBackdrop()

    CompositionLocalProvider(LocalBottomBarClearance provides bottomBarClearance) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentWindowInsets =
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
            ) { innerPadding ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .then(if (glassStyle) Modifier.hazeSource(hazeState) else Modifier)
                            .then(if (glassStyle) Modifier.layerBackdrop(backdrop) else Modifier),
                ) {
                    NavDisplay(
                        entries = entries,
                        modifier = Modifier.fillMaxSize(),
                        onBack = onBack,
                        transitionSpec = { pushTransform() },
                        popTransitionSpec = { popTransform() },
                    )
                }
            }

            AnimatedVisibility(
                visible = showBottomBar,
                enter = fadeIn(animationSpec = tween(150)),
                exit = fadeOut(animationSpec = tween(100)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                when (navBarStyle) {
                    NavBarStyle.STANDARD -> {
                        NormalBottomNavigationBar(
                            items = navItems,
                            selectedIndex = selectedIndex,
                            onTabClick = onTabClick,
                        )
                    }

                    NavBarStyle.GLASS -> {
                        GlassBottomNavigationBar(
                            backdrop = backdrop,
                            items = navItems,
                            selectedIndex = selectedIndex,
                            onTabClick = onTabClick,
                            modifier =
                                Modifier
                                    .navigationBarsPadding()
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                                    ).padding(
                                        horizontal = GlassBottomBarHorizontalPadding,
                                        vertical = GlassBottomBarVerticalPadding,
                                    ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 标签之间切页只淡入淡出；推入/弹出二级页沿用 Cupertino 横滑。
 *
 * 这里与迁到 Navigation 3 之前的 NavHost 四段转场一一对应：
 * `pushTransform` 是 enter/exit，`popTransform` 是 popEnter/popExit，
 * 标签间则一律用同一段 70 ms 线性交叉淡化。NavDisplay 只比 NavHost 多一个
 * 可选的 sizeTransform，默认就是 null，因此没有额外的尺寸动画。
 *
 * 判断依据是 [TopLevelRouteMetadata]：NavEntry 的 `key` 在 1.2.x 里是 private，
 * `contentKey` 只是 `"$key:${key::class}"` 的字符串，都不能直接还原路由。
 */
private fun AnimatedContentTransitionScope<Scene<AppRoute>>.isTabSwitch(): Boolean =
    initialState.metadata[TopLevelRouteKey] == true &&
        targetState.metadata[TopLevelRouteKey] == true

/** Flutter 的 tab switcher 就是 70 ms 线性交叉淡化，进出两侧同参数。 */
private fun AnimatedContentTransitionScope<*>.tabFade(): ContentTransform =
    fadeIn(animationSpec = tween(TabFadeMillis, easing = LinearEasing)) togetherWith
        fadeOut(animationSpec = tween(TabFadeMillis, easing = LinearEasing))

private fun AnimatedContentTransitionScope<Scene<AppRoute>>.pushTransform(): ContentTransform =
    if (isTabSwitch()) {
        tabFade()
    } else {
        PageTransitions.enter() togetherWith PageTransitions.exit()
    }

private fun AnimatedContentTransitionScope<Scene<AppRoute>>.popTransform(): ContentTransform =
    if (isTabSwitch()) {
        tabFade()
    } else {
        PageTransitions.popEnter() togetherWith PageTransitions.popExit()
    }

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    MainScreen()
}
