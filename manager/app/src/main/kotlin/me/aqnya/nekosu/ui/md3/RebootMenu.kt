package me.aqnya.nekosu.ui.md3

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.*
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import me.aqnya.nekosu.ui.viewmodel.RebootViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel

@Composable
internal fun Md3RebootMenu() {
    val viewModel = appViewModel<RebootViewModel> { RebootViewModel(it) }
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.TwoTone.PowerSettingsNew,
                contentDescription = stringResource(R.string.reboot_menu_title),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            viewModel.targets.forEachIndexed { index, target ->
                DropdownMenuItem(
                    text = { Text(stringResource(target.labelRes)) },
                    onClick = {
                        expanded = false
                        viewModel.perform(index)
                    },
                )
            }
        }
    }
}
