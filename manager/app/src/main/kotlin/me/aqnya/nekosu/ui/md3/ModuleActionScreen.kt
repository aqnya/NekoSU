package me.aqnya.nekosu.ui.md3

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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

@Composable
internal fun Md3ModuleActionScreen(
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

    Md3LogScreen(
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
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = if (state.running) 16.dp else 88.dp,
                                top = 8.dp,
                                bottom = 8.dp,
                            ),
                )
            }
        },
    )
}
