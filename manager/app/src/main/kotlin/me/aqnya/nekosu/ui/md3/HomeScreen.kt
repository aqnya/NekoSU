package me.aqnya.nekosu.ui.md3

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.DeviceInfo
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.ui.common.RootTabKey
import me.aqnya.nekosu.ui.theme.LocalMd3SemanticColors
import me.aqnya.nekosu.ui.viewmodel.HomeViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Md3HomeScreen(
    onOpenTab: (RootTabKey) -> Unit,
    modifier: Modifier = Modifier,
    functionalTabs: Boolean = true,
    onOpenInstaller: () -> Unit = {},
) {
    val viewModel = appViewModel<HomeViewModel> { HomeViewModel(it) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    val state by viewModel.state.collectAsState()
    val status = state.status
    val device = state.device
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    if (status.phase == NekoStatus.Phase.Active) {
                        Md3RebootMenu()
                    }
                },
                scrollBehavior = scrollBehavior,
                colors =
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hero") {
                Md3HeroStatusCard(
                    status = status,
                    onClick = onOpenInstaller,
                )
            }
            if (functionalTabs) {
                item(key = "stats") {
                    Md3StatsRow(
                        grantedCount = state.profiles.values.count { it.allowSu },
                        moduleCount = status.moduleCount,
                        onOpenTab = onOpenTab,
                    )
                }
            }
            if (device != null) {
                item(key = "info") {
                    Md3SystemInfoCard(info = device)
                }
            }
            item(key = "support") {
                Md3SupportRow()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Md3HeroStatusCard(
    status: NekoStatus,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalMd3SemanticColors.current

    val targetContainer =
        when (status.phase) {
            NekoStatus.Phase.Active -> cs.primaryContainer
            NekoStatus.Phase.Detached -> sem.warningContainer
            NekoStatus.Phase.Absent -> cs.errorContainer
            NekoStatus.Phase.Checking -> cs.surfaceContainerHigh
        }
    val targetContent =
        when (status.phase) {
            NekoStatus.Phase.Active -> cs.onPrimaryContainer
            NekoStatus.Phase.Detached -> sem.onWarningContainer
            NekoStatus.Phase.Absent -> cs.onErrorContainer
            NekoStatus.Phase.Checking -> cs.onSurface
        }
    val targetIconBg =
        when (status.phase) {
            NekoStatus.Phase.Active -> cs.primary
            NekoStatus.Phase.Detached -> sem.warning
            NekoStatus.Phase.Absent -> cs.error
            NekoStatus.Phase.Checking -> cs.surfaceContainerHighest
        }
    val targetIconTint =
        when (status.phase) {
            NekoStatus.Phase.Active -> cs.onPrimary
            NekoStatus.Phase.Detached -> sem.onWarning
            NekoStatus.Phase.Absent -> cs.onError
            NekoStatus.Phase.Checking -> cs.onSurfaceVariant
        }

    val container by animateColorAsState(targetContainer, tween(280), label = "hero-bg")
    val content by animateColorAsState(targetContent, tween(280), label = "hero-fg")
    val iconBg by animateColorAsState(targetIconBg, tween(280), label = "hero-icon-bg")
    val iconTint by animateColorAsState(targetIconTint, tween(280), label = "hero-icon-fg")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                when (status.phase) {
                    NekoStatus.Phase.Checking -> {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            color = iconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    NekoStatus.Phase.Active -> {
                        Icon(Md3Icons.CheckCircle, contentDescription = null, tint = iconTint, modifier = Modifier.size(28.dp))
                    }

                    NekoStatus.Phase.Detached -> {
                        Icon(Md3Icons.Warning, contentDescription = null, tint = iconTint, modifier = Modifier.size(28.dp))
                    }

                    NekoStatus.Phase.Absent -> {
                        Icon(Md3Icons.ErrorCircle, contentDescription = null, tint = iconTint, modifier = Modifier.size(28.dp))
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text =
                        stringResource(
                            when (status.phase) {
                                NekoStatus.Phase.Checking -> R.string.home_status_checking
                                NekoStatus.Phase.Active -> R.string.home_status_active
                                NekoStatus.Phase.Detached -> R.string.home_status_detached
                                NekoStatus.Phase.Absent -> R.string.home_status_absent
                            },
                        ),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = content,
                )
                val hintRes =
                    when (status.phase) {
                        NekoStatus.Phase.Checking -> R.string.home_status_checking_hint
                        NekoStatus.Phase.Detached -> R.string.home_status_detached_hint
                        NekoStatus.Phase.Absent -> R.string.home_status_absent_hint
                        NekoStatus.Phase.Active -> null
                    }
                if (hintRes != null) {
                    Text(
                        text = stringResource(hintRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.85f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (status.phase == NekoStatus.Phase.Active || status.phase == NekoStatus.Phase.Detached) {
                    FlowRow(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (status.phase == NekoStatus.Phase.Active) {
                            Md3StatusChip(
                                label = "LKM",
                                containerColor = content.copy(alpha = 0.14f),
                                contentColor = content,
                            )
                        }
                        Md3StatusChip(
                            label = "ncore",
                            containerColor = content.copy(alpha = 0.14f),
                            contentColor = content,
                        )
                    }
                }
            }
            Icon(
                imageVector = Md3Icons.ChevronRight,
                contentDescription = null,
                tint = content.copy(alpha = 0.7f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun Md3StatsRow(
    grantedCount: Int,
    moduleCount: Int?,
    onOpenTab: (RootTabKey) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Md3StatCard(
            title = stringResource(R.string.superuser),
            icon = Md3Icons.ShieldCheck,
            count = grantedCount,
            modifier = Modifier.weight(1f),
            onClick = { onOpenTab(RootTabKey.SuperUser) },
        )
        Md3StatCard(
            title = stringResource(R.string.module),
            icon = Md3Icons.Extension,
            count = moduleCount,
            modifier = Modifier.weight(1f),
            onClick = { onOpenTab(RootTabKey.Module) },
        )
    }
}

@Composable
private fun Md3StatCard(
    title: String,
    icon: ImageVector,
    count: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AnimatedContent(
                targetState = count?.toString() ?: "—",
                label = "stat-count",
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                )
            }
        }
    }
}

private data class Md3InfoEntry(
    val icon: ImageVector,
    val label: String,
    val value: String,
)

@Composable
private fun Md3SystemInfoCard(info: DeviceInfo) {
    val cs = MaterialTheme.colorScheme
    val selinux =
        when (info.selinuxStatus) {
            "Enforcing" -> stringResource(R.string.selinux_status_enforcing)
            "Permissive" -> stringResource(R.string.selinux_status_permissive)
            "Disabled" -> stringResource(R.string.selinux_status_disabled)
            else -> stringResource(R.string.selinux_status_unknown)
        }
    val seccomp =
        when (info.seccompStatus) {
            -1 -> stringResource(R.string.seccomp_status_not_supported)
            0 -> stringResource(R.string.seccomp_status_disabled)
            1 -> stringResource(R.string.seccomp_status_strict)
            2 -> stringResource(R.string.seccomp_status_filter)
            else -> stringResource(R.string.seccomp_status_unknown)
        }
    val dividerColor = cs.outlineVariant.copy(alpha = 0.55f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Md3SectionHeader(title = stringResource(R.string.mochi_home_details))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = cs.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Md3InfoPairRow(
                    left = Md3InfoEntry(Md3Icons.Smartphone, stringResource(R.string.home_device_model), info.model),
                    right = Md3InfoEntry(Md3Icons.Apps, stringResource(R.string.home_system_version), info.system),
                    dividerColor = dividerColor,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = dividerColor)
                Md3InfoPairRow(
                    left = Md3InfoEntry(Md3Icons.Memory, stringResource(R.string.home_kernel), md3ShortKernelVersion(info.kernel)),
                    right = Md3InfoEntry(Md3Icons.Security, stringResource(R.string.home_selinux_status), selinux),
                    dividerColor = dividerColor,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = dividerColor)
                Md3InfoPairRow(
                    left = Md3InfoEntry(Md3Icons.Lock, stringResource(R.string.home_seccomp_status), seccomp),
                    right = Md3InfoEntry(Md3Icons.Extension, stringResource(R.string.home_manager_version), info.managerVersion),
                    dividerColor = dividerColor,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = dividerColor)
                Md3InfoCell(
                    entry = Md3InfoEntry(Md3Icons.Fingerprint, stringResource(R.string.home_fingerprint), info.fingerprint),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Md3InfoPairRow(
    left: Md3InfoEntry,
    right: Md3InfoEntry,
    dividerColor: Color,
) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Md3InfoCell(entry = left, modifier = Modifier.weight(1f))
        Box(
            modifier =
                Modifier
                    .padding(vertical = 10.dp)
                    .width(0.5.dp)
                    .fillMaxHeight()
                    .background(dividerColor),
        )
        Md3InfoCell(entry = right, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Md3InfoCell(
    entry: Md3InfoEntry,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = entry.label,
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = entry.value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = cs.onSurface,
        )
    }
}

@Composable
private fun Md3SupportRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Md3SupportCard(
            icon = Md3Icons.Favorite,
            title = stringResource(R.string.home_support_title),
            summary = stringResource(R.string.mochi_home_support_short),
            modifier = Modifier.weight(1f),
        )
        Md3SupportCard(
            icon = Md3Icons.MenuBook,
            title = stringResource(R.string.home_learn_nekosu),
            summary = stringResource(R.string.mochi_home_learn_short),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Md3SupportCard(
    icon: ImageVector,
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable {}
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Md3IconBadge(
                icon = icon,
                size = 34.dp,
                iconSize = 18.dp,
                containerColor = cs.tertiaryContainer,
                contentColor = cs.onTertiaryContainer,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
