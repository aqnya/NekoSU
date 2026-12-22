package me.aqnya.nekosu.ui.md3

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.aqnya.nekosu.R

private const val MD3_OS_TAG = "NekoSU/OpenSource"

private data class Md3LicenseItem(
    val name: String,
    val author: String,
    val license: String,
    val url: String,
)

private val MD3_LICENSES =
    listOf(
        Md3LicenseItem("Jetpack Compose", "Google", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
        Md3LicenseItem("Material 3", "Google", "Apache-2.0", "https://m3.material.io/"),
        Md3LicenseItem("Kotlin", "JetBrains", "Apache-2.0", "https://kotlinlang.org/"),
        Md3LicenseItem("Mochi Compose", "feice11", "MIT", "https://github.com/feice11/mochi-compose"),
        Md3LicenseItem("AndroidX WebKit", "Google", "Apache-2.0", "https://developer.android.com/reference/androidx/webkit/package-summary"),
        Md3LicenseItem("Kotlin Coroutines", "JetBrains", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Md3OpenSourceScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.about_open_source), fontWeight = FontWeight.SemiBold) },
                navigationIcon = { Md3BackButton(onClick = onBack) },
                scrollBehavior = scrollBehavior,
                colors =
                    TopAppBarDefaults.largeTopAppBarColors(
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
                    bottom = innerPadding.calculateBottomPadding() + 28.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "licenses") {
                Md3SectionHeader(stringResource(R.string.about_open_source))
                Md3GroupColumn {
                    MD3_LICENSES.forEachIndexed { index, item ->
                        Md3GroupItem(index = index, count = MD3_LICENSES.size) {
                            Md3PreferenceRow(
                                title = item.name,
                                subtitle = "${item.author} · ${item.license}",
                                chevron = true,
                                onClick = { md3OpenLicenseUrl(context, item.url) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun md3OpenLicenseUrl(
    context: Context,
    url: String,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        Log.w(MD3_OS_TAG, "cannot open $url", e)
    }
}
