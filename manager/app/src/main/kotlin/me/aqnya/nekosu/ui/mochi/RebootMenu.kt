package me.aqnya.nekosu.ui.mochi

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.collections.immutable.toImmutableList
import me.aqnya.nekosu.R
import me.aqnya.nekosu.ui.viewmodel.RebootViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
import ui.feice.mochi.basic.MochiBarIconDropdown
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.icons.MochiIonicon

@Composable
fun RebootMenu() {
    val context = LocalContext.current
    val viewModel = appViewModel<RebootViewModel> { RebootViewModel(it) }
    val rebootLabel = stringResource(R.string.reboot_menu_title)
    var expanded by remember { mutableStateOf(false) }
    val items =
        remember(viewModel.targets) {
            viewModel.targets.map { MochiItem(context.getString(it.labelRes)) }.toImmutableList()
        }
    MochiBarIconDropdown(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        items = items,
        onItemClick = { index ->
            expanded = false
            viewModel.perform(index)
        },
        navId = "home.reboot",
        contentKey = "power",
    ) {
        Box(
            Modifier.semantics { contentDescription = rebootLabel },
        ) {
            MochiIonicon("power")
        }
    }
}
