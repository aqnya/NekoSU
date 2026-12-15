package me.aqnya.nekosu.ui.miuix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.aqnya.nekosu.R
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.preference.ArrowPreference

private const val TAG = "NekoSU/OpenSource"

private data class MiuixLicenseItem(
    val name: String,
    val author: String,
    val license: String,
    val url: String,
)

private val MIUIX_LICENSES =
    listOf(
        MiuixLicenseItem("Jetpack Compose", "Google", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
        MiuixLicenseItem("Material 3", "Google", "Apache-2.0", "https://m3.material.io/"),
        MiuixLicenseItem("Kotlin", "JetBrains", "Apache-2.0", "https://kotlinlang.org/"),
        MiuixLicenseItem("Mochi Compose", "feice11", "MIT", "https://github.com/feice11/mochi-compose"),
        MiuixLicenseItem("Miuix", "compose-miuix-ui", "Apache-2.0", "https://github.com/compose-miuix-ui/miuix"),
        MiuixLicenseItem(
            "AndroidX WebKit",
            "Google",
            "Apache-2.0",
            "https://developer.android.com/reference/androidx/webkit/package-summary",
        ),
        MiuixLicenseItem("Kotlin Coroutines", "JetBrains", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    )

@Composable
fun MiuixOpenSourceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    MiuixPage(title = stringResource(R.string.about_open_source), onBack = onBack) {
        item(key = "licenses") {
            MiuixSection(title = stringResource(R.string.about_open_source)) {
                MIUIX_LICENSES.forEach { item ->
                    ArrowPreference(
                        title = item.name,
                        summary = "${item.author} · ${item.license}",
                        startAction = { MiuixIconTile(MiuixIcons.Link) },
                        onClick = { openLicenseUrl(context, item.url) },
                    )
                }
            }
        }
    }
}

private fun openLicenseUrl(
    context: Context,
    url: String,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        Log.w(TAG, "cannot open $url", e)
    }
}
