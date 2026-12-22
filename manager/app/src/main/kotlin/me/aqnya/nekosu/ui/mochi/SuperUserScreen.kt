package me.aqnya.nekosu.ui.mochi

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.collections.immutable.toImmutableList
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppGroup
import me.aqnya.nekosu.data.AppListAccess
import me.aqnya.nekosu.data.AppSort
import me.aqnya.nekosu.data.SuProfile
import me.aqnya.nekosu.ui.common.rememberHideKeyboard
import me.aqnya.nekosu.ui.viewmodel.SuperUserViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
import me.aqnya.nekosu.ui.mochi.AppIcon
import me.aqnya.nekosu.ui.mochi.TileColors
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupDropdownItem
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListStatusChip
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

private val AppIconSize = 36.dp

private enum class SortType(
    val labelRes: Int,
    val sort: AppSort,
) {
    NAME(R.string.sort_by_name, AppSort.Name),
    PACKAGE_NAME(R.string.sort_by_package_name, AppSort.PackageName),
    INSTALL_TIME(R.string.sort_by_install_time, AppSort.InstallTime),
}

@Composable
fun SuperUserScreen(
    onOpenApp: (AppGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel = appViewModel<SuperUserViewModel> { SuperUserViewModel(it) }
    val state by viewModel.state.collectAsState()
    var searchFocused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val hideKeyboard = rememberHideKeyboard()

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            viewModel.refresh()
        }
    LaunchedEffect(Unit) {
        viewModel.onEnter()
        if (viewModel.consumePermissionPrompt()) {
            permissionLauncher.launch(AppListAccess.PERMISSION)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var firstResume = true
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    if (firstResume) firstResume = false else viewModel.refresh()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val apps = state.apps
    val profiles = state.profiles
    val query = state.query
    val searching = query.isNotBlank()
    val currentSort = SortType.entries.firstOrNull { it.sort == state.sort } ?: SortType.NAME
    val rootHeader = stringResource(R.string.mochi_su_section_root)
    val customHeader = stringResource(R.string.mochi_su_section_custom)
    val othersHeader = stringResource(R.string.mochi_su_section_others)
    val recentHeader = stringResource(R.string.mochi_su_section_recent)
    val sortLabels = SortType.entries.map { stringResource(it.labelRes) }
    val reverseLabel = stringResource(R.string.sort_reverse)
    val systemLabel = stringResource(R.string.show_system_apps)

    MochiLazyLargeTitleScaffold(
        title = stringResource(R.string.superuser),
        modifier = modifier,
        actions = {
            MochiBarGroup(navId = "su.actions") {
                val items =
                    buildList {
                        SortType.entries.forEachIndexed { index, type ->
                            add(MochiItem(sortLabels[index], icon = checkIcon(currentSort == type)))
                        }
                        add(MochiItem(reverseLabel, icon = checkIcon(state.reversed)))
                        add(MochiItem(systemLabel, icon = checkIcon(state.showSystem)))
                    }.toImmutableList()
                MochiBarGroupDropdownItem(
                    expanded = menu,
                    onExpandedChange = { menu = it },
                    items = items,
                    onItemClick = { index ->
                        when {
                            index < SortType.entries.size -> viewModel.setSort(SortType.entries[index].sort)
                            index == SortType.entries.size -> viewModel.toggleReversed()
                            else -> viewModel.toggleShowSystem()
                        }
                    },
                    navId = "su.more",
                    contentKey = "filter",
                ) { MochiIonicon("filter") }
            }
        },
        searchBar =
            if (apps != null && state.restricted) {
                null
            } else {
                {
                    Box(Modifier.onFocusChanged { searchFocused = it.hasFocus }) {
                        MochiSearchBar(
                            query = query,
                            onQueryChange = viewModel::setQuery,
                            onSearch = { hideKeyboard() },
                            placeholder = stringResource(R.string.mochi_search_apps),
                            onCancel = {
                                viewModel.setQuery("")
                                hideKeyboard()
                            },
                        )
                    }
                }
            },
        onRefresh = { runRefresh { viewModel.refreshNow() } },
    ) {
        if (apps == null) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            }
        } else if (state.restricted) {
            item(key = "perm") {
                PermissionNotice(
                    miuiFamily = state.miuiFamily,
                    onOpen = { AppListAccess.openPermissionSettings(context) },
                    onRetry = { viewModel.refresh() },
                )
            }
        } else {
            val filtered = state.filtered
            val rooted = state.sections.rooted
            val custom = state.sections.custom
            val others = state.sections.others
            val recent = state.recent
            when {
                filtered.isEmpty() -> {
                    item(key = "empty") {
                        MochiEmptyState(
                            stringResource(R.string.mochi_no_results),
                            icon = { MochiIonicon("search", size = 44.dp) },
                        )
                    }
                }

                searching -> {
                    mochiListSection(key = "results") {
                        rows(filtered, key = { it.uid }) { group ->
                            AppRow(group, profiles[group.uid], onClick = { onOpenApp(group) })
                        }
                    }
                }

                searchFocused && recent.isNotEmpty() -> {
                    item(key = "recent") {
                        MochiListSection(header = recentHeader) {
                            MochiListCard {
                                recent.forEach { group ->
                                    AppRow(group, profiles[group.uid], onClick = { onOpenApp(group) })
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (rooted.isNotEmpty()) {
                        mochiListSection(key = "rooted", header = rootHeader) {
                            rows(rooted, key = { it.uid }) { group ->
                                AppRow(group, profiles[group.uid], showRoot = false, onClick = { onOpenApp(group) })
                            }
                        }
                    }
                    if (custom.isNotEmpty()) {
                        mochiListSection(key = "custom", header = customHeader) {
                            rows(custom, key = { it.uid }) { group ->
                                AppRow(group, profiles[group.uid], showCustom = false, onClick = { onOpenApp(group) })
                            }
                        }
                    }
                    if (others.isNotEmpty()) {
                        mochiListSection(key = "others", header = othersHeader) {
                            rows(others, key = { it.uid }) { group ->
                                AppRow(group, profiles[group.uid], onClick = { onOpenApp(group) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppRow(
    group: AppGroup,
    profile: SuProfile?,
    showRoot: Boolean = true,
    showCustom: Boolean = true,
    onClick: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val app = group.primary
    val root = showRoot && profile?.allowSu == true
    val customTag = showCustom && profile?.isCustom == true
    val hasTags = root || customTag || group.userId != 0
    val accent = if (profile?.allowSu == true) TileColors.Green else TileColors.Blue
    val sharedSummary = stringResource(R.string.group_contains_apps, group.apps.size)
    val subtitle =
        when {
            group.matchedPackages.isNotEmpty() -> group.matchedPackages.joinToString(", ")
            group.shared -> "$sharedSummary · UID ${group.uid}"
            else -> app.packageName
        }
    MochiListRow(
        group.title,
        subtitle = subtitle,
        leading = { AppIcon(app.packageName, app.label, accent, AppIconSize) },
        leadingSize = AppIconSize,
        trailing =
            if (hasTags) {
                {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        maxItemsInEachRow = 2,
                    ) {
                        if (root) MochiListStatusChip("ROOT")
                        if (customTag) {
                            MochiListStatusChip("CUSTOM", containerColor = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer)
                        }
                        if (group.userId != 0) {
                            MochiListStatusChip(
                                "USER ${group.userId}",
                                containerColor = cs.surfaceVariant,
                                contentColor = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                null
            },
        chevron = true,
        onClick = onClick,
        leadingStyle = MochiListLeadingStyle.Tile,
    )
}

private fun checkIcon(on: Boolean): (@Composable (androidx.compose.ui.graphics.Color) -> Unit)? =
    if (on) {
        { tint -> MochiIonicon("checkmark", tint = tint) }
    } else {
        null
    }

@Composable
private fun PermissionNotice(
    miuiFamily: Boolean,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    MochiListSection(header = stringResource(R.string.su_perm_section)) {
        MochiListCard {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MochiIonicon("shield-half", tint = cs.primary, size = 20.dp)
                    Text(
                        stringResource(R.string.su_perm_title),
                        style = MochiTheme.textStyles.navTitle,
                        color = cs.onSurface,
                    )
                }
                Text(
                    stringResource(
                        if (miuiFamily) R.string.su_perm_summary else R.string.su_perm_summary_generic,
                    ),
                    style = MochiTheme.textStyles.footnote,
                    color = cs.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiButton(onClick = onOpen, style = MochiButtonStyle.Filled) {
                        Text(stringResource(R.string.su_perm_open))
                    }
                    MochiButton(onClick = onRetry, style = MochiButtonStyle.Tonal) {
                        Text(stringResource(R.string.su_perm_retry))
                    }
                }
            }
        }
    }
}
