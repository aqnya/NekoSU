package me.aqnya.nekosu.ui.mochi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.registry.ModuleRepoSource
import me.aqnya.nekosu.data.registry.RepoCatalog
import me.aqnya.nekosu.data.registry.RepoModule
import me.aqnya.nekosu.data.registry.filterRepoModules
import me.aqnya.nekosu.ui.common.rememberHideKeyboard
import me.aqnya.nekosu.ui.mochi.RepoIcon
import me.aqnya.nekosu.ui.mochi.runRefresh
import me.aqnya.nekosu.ui.viewmodel.ModuleRepoViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupDropdownItem
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListStatusChip
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

typealias RepoSort = me.aqnya.nekosu.data.registry.RepoSort

private val me.aqnya.nekosu.data.registry.RepoSort.labelRes: Int
    get() =
        when (this) {
            me.aqnya.nekosu.data.registry.RepoSort.UPDATED -> R.string.repo_sort_updated
            me.aqnya.nekosu.data.registry.RepoSort.NAME -> R.string.repo_sort_name
            me.aqnya.nekosu.data.registry.RepoSort.STARS -> R.string.repo_sort_stars
        }

internal fun repoModules(
    catalog: RepoCatalog?,
    query: String,
    sort: RepoSort,
): List<RepoModule> = filterRepoModules(catalog, query, sort)

@Composable
fun ModuleRepoScreen(
    onBack: () -> Unit,
    onOpenModule: (RepoModule) -> Unit,
    modifier: Modifier = Modifier,
    source: ModuleRepoSource? = null,
) {
    val context = LocalContext.current
    val viewModel =
        appViewModel<ModuleRepoViewModel>(key = "module-repo") {
            ModuleRepoViewModel(it, sourceOverride = source)
        }
    val state by viewModel.state.collectAsState()
    var menu by remember { mutableStateOf(false) }
    val hideKeyboard = rememberHideKeyboard()

    val catalog = state.catalog
    val error = state.error
    val loading = state.loading
    val query = state.query
    val sort = state.sort
    val modules = state.modules
    val searching = state.searching
    val sortLabels = RepoSort.entries.map { context.getString(it.labelRes) }
    val iconDir = viewModel.iconDir

    MochiLazyLargeTitleScaffold(
        title = stringResource(R.string.repo_title),
        subtitle = stringResource(R.string.repo_subtitle),
        modifier = modifier,
        navigationIcon = { MochiBackButton(onClick = onBack) },
        actions = {
            MochiBarGroup(navId = "repo.actions") {
                MochiBarGroupDropdownItem(
                    expanded = menu,
                    onExpandedChange = { menu = it },
                    items =
                        RepoSort.entries
                            .mapIndexed { index, item ->
                                MochiItem(sortLabels[index], icon = checkIcon(sort == item))
                            }.toImmutableList(),
                    onItemClick = { viewModel.setSort(RepoSort.entries[it]) },
                    navId = "repo.sort",
                    contentKey = "filter",
                ) { MochiIonicon("filter") }
            }
        },
        searchBar = {
            MochiSearchBar(
                query = query,
                onQueryChange = viewModel::setQuery,
                onSearch = { hideKeyboard() },
                placeholder = stringResource(R.string.repo_search),
                onCancel = {
                    viewModel.setQuery("")
                    hideKeyboard()
                },
            )
        },
        onRefresh = { runRefresh(timeoutMs = 30_000) { viewModel.reloadNow() } },
    ) {
        val current = catalog
        when {
            current == null && loading -> {
                item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
            }

            current == null -> {
                item(key = "failed") {
                    val noPermission = error is SecurityException
                    MochiEmptyState(
                        title = stringResource(R.string.repo_load_failed),
                        message =
                            stringResource(
                                if (noPermission) {
                                    R.string.repo_load_failed_permission
                                } else {
                                    R.string.repo_load_failed_hint
                                },
                            ),
                        icon = { MochiIonicon("cloud-offline", size = 44.dp) },
                        action = {
                            if (!noPermission) {
                                MochiButton(
                                    onClick = { viewModel.reload() },
                                    style = MochiButtonStyle.Tonal,
                                ) {
                                    Text(stringResource(R.string.repo_retry))
                                }
                            }
                        },
                    )
                }
            }

            else -> {
                if (current.stale) {
                    item(key = "stale") {
                        Text(
                            stringResource(R.string.repo_stale),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            style = MochiTheme.textStyles.footnote,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (modules.isEmpty()) {
                    item(key = "empty") {
                        MochiEmptyState(
                            stringResource(if (searching) R.string.repo_no_results else R.string.repo_empty),
                            icon = { MochiIonicon(if (searching) "search" else "storefront", size = 44.dp) },
                        )
                    }
                } else {
                    mochiListSection(key = "modules") {
                        rows(modules, key = { it.id }) { module ->
                            RepoRow(module = module, iconDir = iconDir, onClick = { onOpenModule(module) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepoRow(
    module: RepoModule,
    iconDir: java.io.File,
    onClick: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    MochiListRow(
        module.name,
        subtitle = module.summary.ifBlank { module.authorText },
        leading = { RepoIcon(module.iconUrl, module.name, iconDir, size = 40.dp) },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                module.stars?.let { stars ->
                    MochiListStatusChip(
                        "$stars",
                        containerColor = cs.onSurface.copy(alpha = 0.06f),
                        contentColor = cs.onSurfaceVariant,
                    )
                }
                if (module.version.isNotBlank()) {
                    Text(
                        shortVersion(module.version),
                        style = MochiTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
        chevron = true,
        onClick = onClick,
        leadingStyle = MochiListLeadingStyle.Tile,
    )
}

internal fun shortVersion(version: String): String {
    val body =
        version
            .substringBefore('(')
            .substringBefore('+')
            .trim()
    return if (body.length > 16) body.take(15) + "…" else body.ifBlank { version }
}

private fun checkIcon(on: Boolean): (@Composable (androidx.compose.ui.graphics.Color) -> Unit)? =
    if (on) {
        { tint -> MochiIonicon("checkmark", tint = tint) }
    } else {
        null
    }
