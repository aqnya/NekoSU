package me.aqnya.nekosu.ui.miuix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.NekoStatus
import me.aqnya.nekosu.data.NekoStatusRepository
import me.aqnya.nekosu.data.installer.InitBootInstallSession
import me.aqnya.nekosu.data.installer.InitBootInstaller
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val TAG = "NekoSU/InitBoot"

@Composable
fun MiuixInitBootInstallScreen(onBack: () -> Unit) {
    val installMethodNames =
        listOf(
            stringResource(R.string.install_method_auto),
            stringResource(R.string.install_method_manual),
        )
    val status by NekoStatusRepository.state.collectAsState()
    val context = LocalContext.current
    val session by InitBootInstallSession.state.collectAsState()

    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var imageName by remember { mutableStateOf<String?>(null) }
    var localKoUri by remember { mutableStateOf<Uri?>(null) }
    var localKoName by remember { mutableStateOf<String?>(null) }
    var autoKo by remember { mutableStateOf<String?>(null) }
    var currentKmi by remember { mutableStateOf<String?>(null) }
    var koCandidates by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedKmiIndex by remember { mutableIntStateOf(0) }
    var selectedInstallMethodIndex by remember {
        mutableIntStateOf(if (status.phase == NekoStatus.Phase.Active) 0 else 1)
    }
    val pickImage =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                persistRead(context, uri)
                imageUri = uri
                imageName = displayName(context, uri)
            }
        }
    val pickKo =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                persistRead(context, uri)
                localKoUri = uri
                localKoName = displayName(context, uri)
            }
        }

    LaunchedEffect(Unit) {
        val candidates = InitBootInstaller.koCandidates(context)
        val kmi = InitBootInstaller.currentKmi()
        autoKo = InitBootInstaller.autoKo(context)
        currentKmi = kmi
        koCandidates = candidates
        val defaultIndex =
            candidates
                .indexOfFirst { it.removeSuffix("_nksu.ko") == kmi }
                .takeIf { it >= 0 }
                ?: candidates.indexOf(autoKo).takeIf { it >= 0 }
                ?: 0
        selectedKmiIndex = defaultIndex
    }

    fun leave() {
        if (session.running) return
        InitBootInstallSession.dismiss()
        onBack()
    }

    if (session.running || session.log.isNotEmpty()) {
        MiuixLogScreen(
            title = miuixLogTitleOf(session),
            text = session.log,
            running = session.running,
            onExit = { leave() },
            saveFileNamePrefix = "NekoSU_init_boot",
            footer = { MiuixInstallResult(session) },
        )
        return
    }

    val kmiNames = koCandidates.map { it.removeSuffix("_nksu.ko") }
    val koName =
        if (localKoUri != null) {
            null
        } else {
            kmiNames.getOrNull(selectedKmiIndex)?.let { kmi ->
                koCandidates.firstOrNull { it.removeSuffix("_nksu.ko") == kmi }
            } ?: autoKo
        }
    val canPatch =
        (selectedInstallMethodIndex == 0 || imageUri != null) &&
            (localKoUri != null || koName != null) &&
            !session.running

    MiuixPage(
        title = stringResource(R.string.installer_title),
        onBack = { leave() },
    ) {
        item(key = "module") {
            MiuixSection(title = stringResource(R.string.installer_section_module)) {
                if (status.phase == NekoStatus.Phase.Active) {
                    OverlayDropdownPreference(
                        title = stringResource(R.string.installer_method),
                        items = installMethodNames,
                        selectedIndex = selectedInstallMethodIndex,
                        onSelectedIndexChange = { selectedInstallMethodIndex = it },
                    )
                }
                ArrowPreference(
                    title = stringResource(R.string.installer_module),
                    summary = localKoName ?: koName ?: stringResource(R.string.installer_module_missing),
                    startAction = { MiuixIconTile(MiuixIcons.File) },
                    onClick = { pickKo.launch(arrayOf("*/*")) },
                )
                if (localKoUri == null && kmiNames.isNotEmpty()) {
                    OverlayDropdownPreference(
                        title = stringResource(R.string.installer_kmi),
                        items = kmiNames,
                        selectedIndex = selectedKmiIndex,
                        onSelectedIndexChange = { selectedKmiIndex = it },
                    )
                }
            }
        }
        if (selectedInstallMethodIndex != 0) {
            item(key = "image") {
                MiuixSection(title = stringResource(R.string.installer_section_image)) {
                    ArrowPreference(
                        title = stringResource(R.string.installer_image),
                        summary = imageName ?: stringResource(R.string.installer_image_none),
                        startAction = { MiuixIconTile(MiuixIcons.Download) },
                        onClick = { pickImage.launch(arrayOf("*/*")) },
                    )
                }
            }
        }
        item(key = "patch") {
            TextButton(
                text =
                    stringResource(
                        if (selectedInstallMethodIndex == 0) R.string.start_install else R.string.installer_generate,
                    ),
                onClick = {
                    InitBootInstallSession.startImage(
                        context,
                        imageUri,
                        koName,
                        localKoUri,
                        auto = selectedInstallMethodIndex == 0,
                    )
                },
                enabled = canPatch,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun miuixLogTitleOf(session: InitBootInstallSession.State): String =
    stringResource(
        when {
            session.running -> R.string.installer_running
            session.success == true -> R.string.installer_success_title
            session.done -> R.string.installer_failed
            else -> R.string.installer_title
        },
    )

@Composable
private fun MiuixInstallResult(session: InitBootInstallSession.State) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        session.result?.let { result ->
            Text(
                text = stringResource(R.string.installer_success, result),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        if (session.done && session.success == false) {
            Text(
                text = stringResource(R.string.installer_failed),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.error,
            )
        }
    }
}

private fun persistRead(
    context: Context,
    uri: Uri,
) {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (e: Exception) {
        Log.w(TAG, "cannot keep read access to $uri across reboots", e)
    }
}

private fun displayName(
    context: Context,
    uri: Uri,
): String {
    if (uri.scheme == "content") {
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "init_boot.img"
}
