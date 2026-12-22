package me.aqnya.nekosu.ui.md3

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.AppTheme
import me.aqnya.nekosu.data.Md3ColorPreset
import me.aqnya.nekosu.data.Md3DarkMode
import me.aqnya.nekosu.ui.theme.LocalMd3IsDark
import me.aqnya.nekosu.ui.theme.previewColor
import me.aqnya.nekosu.ui.viewmodel.ThemeViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Md3ThemeScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = appViewModel<ThemeViewModel> { ThemeViewModel(it) }
    val appearance by viewModel.state.collectAsState()
    val isDark = LocalMd3IsDark.current
    val cs = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.settings_theme), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.settings_theme_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = { Md3BackButton(onClick = onBack) },
                scrollBehavior = scrollBehavior,
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = cs.background,
                        scrolledContainerColor = cs.surfaceContainer,
                    ),
            )
        },
        containerColor = cs.background,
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
            item(key = "preview") {
                Md3ThemePreviewCard()
            }

            item(key = "style") {
                Md3SectionHeader(stringResource(R.string.theme_section_style))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.theme_ui_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AppTheme.entries.forEachIndexed { index, theme ->
                                SegmentedButton(
                                    selected = appearance.theme == theme,
                                    onClick = { viewModel.setTheme(theme) },
                                    shape = SegmentedButtonDefaults.itemShape(index, AppTheme.entries.size),
                                ) {
                                    Text(
                                        stringResource(
                                            when (theme) {
                                                AppTheme.Mochi -> R.string.theme_ui_mochi
                                                AppTheme.Material3 -> R.string.theme_ui_material3
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "palette") {
                Md3SectionHeader(stringResource(R.string.theme_md3_section_palette))
                Md3GroupColumn {
                    Md3GroupItem(index = 0, count = 3) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Md3IconBadge(
                                    icon = Md3Icons.DarkMode,
                                    containerColor = cs.secondaryContainer,
                                    contentColor = cs.onSecondaryContainer,
                                )
                                Text(
                                    text = stringResource(R.string.theme_md3_dark_mode),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = cs.onSurface,
                                )
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                Md3DarkMode.entries.forEachIndexed { index, mode ->
                                    SegmentedButton(
                                        selected = appearance.md3DarkMode == mode,
                                        onClick = { viewModel.setMd3DarkMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(index, Md3DarkMode.entries.size),
                                    ) {
                                        Text(
                                            stringResource(
                                                when (mode) {
                                                    Md3DarkMode.System -> R.string.theme_md3_dark_mode_system
                                                    Md3DarkMode.Light -> R.string.theme_md3_dark_mode_light
                                                    Md3DarkMode.Dark -> R.string.theme_md3_dark_mode_dark
                                                },
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Md3GroupItem(index = 1, count = 3) {
                        Md3PreferenceRow(
                            title = stringResource(R.string.theme_md3_dynamic_color),
                            subtitle = stringResource(R.string.theme_md3_dynamic_color_summary),
                            leading = {
                                Md3IconBadge(
                                    icon = Md3Icons.Colorize,
                                    containerColor = cs.primaryContainer,
                                    contentColor = cs.onPrimaryContainer,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = appearance.md3DynamicColor,
                                    onCheckedChange = viewModel::setMd3DynamicColor,
                                )
                            },
                            onClick = { viewModel.setMd3DynamicColor(!appearance.md3DynamicColor) },
                        )
                    }
                    Md3GroupItem(index = 2, count = 3) {
                        Md3PreferenceRow(
                            title = stringResource(R.string.theme_md3_pure_black),
                            subtitle = stringResource(R.string.theme_md3_pure_black_summary),
                            enabled = isDark,
                            leading = {
                                Md3IconBadge(
                                    icon = Md3Icons.Contrast,
                                    containerColor = cs.surfaceContainerHighest,
                                    contentColor = cs.onSurfaceVariant,
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = appearance.md3PureBlack,
                                    onCheckedChange = viewModel::setMd3PureBlack,
                                    enabled = isDark,
                                )
                            },
                            onClick = { if (isDark) viewModel.setMd3PureBlack(!appearance.md3PureBlack) },
                        )
                    }
                }
            }

            item(key = "presets") {
                AnimatedVisibility(visible = !appearance.md3DynamicColor) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.theme_md3_color_preset),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = cs.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.theme_md3_color_preset_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Md3ColorPreset.entries.forEach { preset ->
                                    val selected = appearance.md3ColorPreset == preset
                                    val swatchColor = preset.previewColor(isDark)
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier =
                                            Modifier
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { viewModel.setMd3ColorPreset(preset) }
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                    ) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchColor)
                                                    .then(
                                                        if (selected) {
                                                            Modifier.border(3.dp, cs.onSurface, CircleShape)
                                                        } else {
                                                            Modifier
                                                        },
                                                    ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Md3Icons.Check,
                                                    contentDescription = null,
                                                    tint = if (isDark) cs.surface else cs.onPrimary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text =
                                                stringResource(
                                                    when (preset) {
                                                        Md3ColorPreset.Ocean -> R.string.theme_md3_preset_ocean
                                                        Md3ColorPreset.Sakura -> R.string.theme_md3_preset_sakura
                                                        Md3ColorPreset.Forest -> R.string.theme_md3_preset_forest
                                                        Md3ColorPreset.Lavender -> R.string.theme_md3_preset_lavender
                                                        Md3ColorPreset.Amber -> R.string.theme_md3_preset_amber
                                                    },
                                                ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) cs.primary else cs.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Md3ThemePreviewCard() {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.theme_md3_preview),
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(cs.primary))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(cs.secondary))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(cs.tertiary))
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = cs.primaryContainer,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(cs.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Md3Icons.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier
                                .width(96.dp)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(cs.onPrimaryContainer.copy(alpha = 0.8f)),
                        )
                        Box(
                            Modifier
                                .width(140.dp)
                                .height(7.dp)
                                .clip(CircleShape)
                                .background(cs.onPrimaryContainer.copy(alpha = 0.35f)),
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.weight(1f).height(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = cs.secondaryContainer,
                ) {}
                Surface(
                    modifier = Modifier.weight(1f).height(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = cs.tertiaryContainer,
                ) {}
                Surface(
                    modifier = Modifier.weight(1f).height(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerHighest,
                ) {}
            }
        }
    }
}
