package me.aqnya.nekosu.ui.mochi

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.aqnya.nekosu.R
import me.aqnya.nekosu.ui.viewmodel.ModuleActionViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
import ui.feice.mochi.basic.Text
import ui.feice.mochi.theme.MochiTheme

@Composable
fun ModuleActionScreen(
    moduleId: String,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = appViewModel<ModuleActionViewModel> { ModuleActionViewModel() }
    val state by viewModel.state.collectAsState()
    LaunchedEffect(moduleId) { viewModel.ensureStarted(moduleId) }

    val status =
        when {
            state.error != null -> stringResource(R.string.module_action_failed, state.error.orEmpty())
            state.running -> stringResource(R.string.module_action_running)
            state.exitCode != null -> stringResource(R.string.module_action_finished, state.exitCode ?: 0)
            else -> ""
        }
    val text =
        state.text.ifBlank {
            if (state.running) "" else stringResource(R.string.module_action_empty)
        }

    LogScreen(
        title = stringResource(R.string.module_action_title, state.moduleName.ifBlank { moduleId }),
        text = text,
        running = state.running,
        onExit = {
            viewModel.cancel()
            viewModel.dismiss()
            onExit()
        },
        modifier = modifier,
        saveFileNamePrefix = "NekoSU_module_action_$moduleId",
        footer = {
            if (status.isNotBlank()) {
                Text(
                    text = status,
                    style = MochiTheme.textStyles.footnote,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        },
    )
}
