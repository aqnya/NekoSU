package me.aqnya.nekosu.ui.mochi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.KernelFeature
import me.aqnya.nekosu.ui.viewmodel.KernelFeatureViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow

@Composable
fun KernelFeatureSection() {
    val viewModel = appViewModel<KernelFeatureViewModel> { KernelFeatureViewModel() }
    val state by viewModel.state.collectAsState()

    if (state.features.isEmpty()) return

    state.features.forEach { feature ->
        MochiListRow(
            feature.label(),
            subtitle = feature.summary(),
            enabled = !state.busy,
            leading = { Tile(feature.icon(), TileColors.Green, !state.busy) },
            trailing = {
                MochiSwitch(
                    feature.enabled,
                    onCheckedChange = { checked -> viewModel.setEnabled(feature.id, checked) },
                    enabled = !state.busy,
                )
            },
            leadingStyle = MochiListLeadingStyle.Tile,
        )
    }
}

@Composable
private fun KernelFeature.Info.label(): String =
    when (id) {
        KernelFeature.SELINUX_HIDE -> stringResource(R.string.settings_selinux_hide)
        KernelFeature.UMOUNT -> stringResource(R.string.settings_kernel_umount)
        else -> name
    }

@Composable
private fun KernelFeature.Info.summary(): String? =
    when (id) {
        KernelFeature.SELINUX_HIDE -> stringResource(R.string.settings_selinux_hide_summary)
        KernelFeature.UMOUNT -> stringResource(R.string.settings_kernel_umount_summary)
        else -> null
    }

private fun KernelFeature.Info.icon(): String =
    when (id) {
        KernelFeature.SELINUX_HIDE -> "eye-off"
        KernelFeature.UMOUNT -> "layers"
        else -> "tune"
    }
