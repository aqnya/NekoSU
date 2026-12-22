package me.aqnya.nekosu.ui.mochi

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import me.aqnya.nekosu.ui.mochi.Tile
import me.aqnya.nekosu.ui.mochi.TileColors
import me.aqnya.nekosu.ui.viewmodel.AboutViewModel
import me.aqnya.nekosu.ui.viewmodel.appViewModel
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold

private const val REPOSITORY_URL = "https://github.com/nksu-crew/NekoSU"

private const val TAG = "NekoSU/About"

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenOpenSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel = appViewModel<AboutViewModel> { AboutViewModel(it) }
    val versionName by viewModel.versionName.collectAsState()
    val unknown = stringResource(R.string.about_unknown_version)

    MochiLazyLargeTitleScaffold(
        title = stringResource(R.string.about),
        modifier = modifier,
        navigationIcon = { MochiBackButton(onClick = onBack) },
    ) {
        item(key = "information") {
            MochiListSection(header = stringResource(R.string.about_information)) {
                MochiListRow(
                    stringResource(R.string.home_manager_version),
                    value = versionName ?: unknown,
                    leading = { Tile("information-circle", TileColors.Blue) },
                    leadingStyle = MochiListLeadingStyle.Tile,
                )
                MochiListRow(
                    stringResource(R.string.about_license),
                    value = stringResource(R.string.about_license_value),
                    leading = { Tile("document-text", TileColors.Gray) },
                    leadingStyle = MochiListLeadingStyle.Tile,
                )
            }
        }

        item(key = "project") {
            MochiListSection(header = stringResource(R.string.about_project)) {
                MochiListRow(
                    stringResource(R.string.about_repository),
                    subtitle = stringResource(R.string.about_repository_summary),
                    leading = { Tile("code-slash", TileColors.Indigo) },
                    chevron = true,
                    onClick = { openUrl(context, REPOSITORY_URL) },
                    leadingStyle = MochiListLeadingStyle.Tile,
                )
                MochiListRow(
                    stringResource(R.string.about_open_source),
                    subtitle = stringResource(R.string.about_open_source_summary),
                    leading = { Tile("sparkles", TileColors.Green) },
                    chevron = true,
                    onClick = onOpenOpenSource,
                    leadingStyle = MochiListLeadingStyle.Tile,
                )
            }
        }
    }
}

private fun openUrl(
    context: Context,
    url: String,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        Log.w(TAG, "cannot open $url", e)
    }
}
