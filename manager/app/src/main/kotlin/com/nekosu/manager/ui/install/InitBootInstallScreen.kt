// SPDX-License-Identifier: GPL-3.0-or-later
package com.nekosu.manager.ui.install

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nekosu.manager.R
import com.nekosu.manager.data.installer.InitBootInstallSession
import com.nekosu.manager.data.installer.InitBootInstaller
import com.nekosu.manager.data.installer.InstallerKernelInfo
import com.nekosu.manager.data.installer.PartitionAccess
import com.nekosu.manager.ui.mochi.KsuTile
import com.nekosu.manager.ui.mochi.KsuTileColors
import com.nekosu.manager.ui.mochi.MochiFootnote
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

/** Root/partition probe shown in the direct-install section. */
private data class RootProbe(
    val checked: Boolean = false,
    val available: Boolean = false,
    val current: String? = null,
    val inactive: String? = null,
)

/**
 * init_boot installer page.
 *
 * Supports exactly one target (`init_boot`) and two strategies:
 * - image: patch a user-selected `init_boot.img`, export it to Download;
 * - direct: dump the live/inactive `init_boot` partition, patch and write it
 *   back (requires root).
 *
 * vendor_boot and the `boot` fallback used on Android 12 are intentionally not
 * exposed: this build only installs the init wrapper layout.
 */
@Composable
fun InitBootInstallScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val session by InitBootInstallSession.state.collectAsState()

    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var imageName by remember { mutableStateOf<String?>(null) }
    var localKoUri by remember { mutableStateOf<Uri?>(null) }
    var localKoName by remember { mutableStateOf<String?>(null) }
    var autoKo by remember { mutableStateOf<String?>(null) }
    var currentKmi by remember { mutableStateOf<String?>(null) }
    var probe by remember { mutableStateOf(RootProbe()) }
    var pendingPartition by remember { mutableStateOf<String?>(null) }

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
        autoKo = InitBootInstaller.autoKo(context)
        currentKmi = InstallerKernelInfo.currentKmi()
        probe =
            withContext(Dispatchers.IO) {
                if (!PartitionAccess.hasRoot()) {
                    RootProbe(checked = true, available = false)
                } else {
                    val slot = PartitionAccess.currentSlotSuffix()
                    val current = PartitionAccess.findPartition("init_boot", slot, allowSlotless = true)
                    val inactiveSlot = PartitionAccess.inactiveSlotSuffix()
                    val inactive =
                        inactiveSlot?.let {
                            PartitionAccess.findPartition("init_boot", it, allowSlotless = false)
                        }
                    RootProbe(checked = true, available = true, current = current, inactive = inactive)
                }
            }
    }

    // A partition write must not be interrupted by a back gesture.
    BackHandler(enabled = session.running) {}

    fun leave() {
        if (session.running) return
        InitBootInstallSession.dismiss()
        onBack()
    }

    val koName = if (localKoUri == null) autoKo else null
    val canPatch = imageUri != null && (localKoUri != null || autoKo != null) && !session.running
    val canDirect = (localKoUri != null || autoKo != null) && !session.running

    MochiLazyLargeTitleScaffold(
        title = stringResource(R.string.installer_title),
        modifier = modifier,
        navigationIcon = { MochiBackButton(onClick = { leave() }) },
    ) {
        item(key = "note") {
            MochiListCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.installer_subtitle), style = MochiTheme.textStyles.subhead)
                    Text(
                        stringResource(R.string.installer_note),
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "target") {
            MochiListSection(header = stringResource(R.string.installer_section_target)) {
                MochiListRow(
                    stringResource(R.string.installer_target),
                    value = "init_boot",
                    leading = { KsuTile("phone-portrait", KsuTileColors.Blue) },
                )
            }
        }

        item(key = "module") {
            MochiListSection(
                header = stringResource(R.string.installer_section_module),
                footer =
                    when {
                        localKoName != null -> stringResource(R.string.installer_module_local, localKoName.orEmpty())
                        autoKo == null -> stringResource(R.string.installer_module_missing)
                        currentKmi != null -> currentKmi
                        else -> null
                    },
            ) {
                MochiListRow(
                    stringResource(R.string.installer_module),
                    value = localKoName ?: autoKo ?: stringResource(R.string.installer_module_missing),
                    leading = { KsuTile("cube", KsuTileColors.Indigo) },
                    chevron = true,
                    onClick = { pickKo.launch(arrayOf("*/*")) },
                )
            }
        }

        item(key = "image") {
            MochiListSection(header = stringResource(R.string.installer_section_image)) {
                MochiListRow(
                    stringResource(R.string.installer_image),
                    value = imageName ?: stringResource(R.string.installer_image_none),
                    subtitle = stringResource(R.string.installer_fastboot),
                    leading = { KsuTile("document-attach", KsuTileColors.Green) },
                    chevron = true,
                    onClick = { pickImage.launch(arrayOf("*/*")) },
                )
            }
        }

        item(key = "patch") {
            MochiButton(
                onClick = {
                    val uri = imageUri
                    if (uri != null) {
                        InitBootInstallSession.startImage(context, uri, koName, localKoUri)
                    }
                },
                enabled = canPatch,
                style = MochiButtonStyle.Filled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(if (session.running) R.string.installer_running else R.string.installer_generate))
            }
        }

        item(key = "direct") {
            MochiListSection(
                header = stringResource(R.string.installer_section_direct),
                footer =
                    stringResource(
                        when {
                            !probe.checked -> R.string.installer_direct_hint
                            probe.available -> R.string.installer_direct_hint
                            else -> R.string.installer_direct_no_root
                        },
                    ),
            ) {
                if (!probe.checked) {
                    MochiFootnote(stringResource(R.string.installer_direct_hint))
                } else if (probe.available) {
                    probe.current?.let { partition ->
                        MochiListRow(
                            stringResource(R.string.installer_direct_current),
                            subtitle = partition,
                            leading = { KsuTile("save", KsuTileColors.Orange) },
                            chevron = true,
                            onClick = { if (canDirect) pendingPartition = partition },
                        )
                    }
                    probe.inactive?.let { partition ->
                        MochiListRow(
                            stringResource(R.string.installer_direct_inactive),
                            subtitle = partition,
                            leading = { KsuTile("swap-horizontal", KsuTileColors.Purple) },
                            chevron = true,
                            onClick = { if (canDirect) pendingPartition = partition },
                        )
                    }
                    if (probe.current == null && probe.inactive == null) {
                        MochiFootnote(stringResource(R.string.installer_direct_no_root))
                    }
                } else {
                    MochiFootnote(stringResource(R.string.installer_direct_no_root))
                }
            }
        }

        if (session.running || session.log.isNotEmpty()) {
            item(key = "log") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.installer_log), style = MochiTheme.textStyles.subhead)
                    MochiListCard {
                        SelectionContainer {
                            Text(
                                session.log.ifBlank { stringResource(R.string.installer_running) },
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                style = MochiTheme.textStyles.footnote.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            )
                        }
                    }
                    session.result?.let { result ->
                        Text(
                            stringResource(R.string.installer_success, result),
                            style = MochiTheme.textStyles.footnote,
                            color = MochiTheme.colorScheme.primary,
                        )
                    }
                    if (session.done && session.success == false) {
                        Text(
                            stringResource(R.string.installer_failed),
                            style = MochiTheme.textStyles.footnote,
                            color = MochiTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    pendingPartition?.let { partition ->
        MochiDialog(
            visible = true,
            onDismissRequest = { pendingPartition = null },
            title = stringResource(R.string.installer_direct_confirm_title),
            message = stringResource(R.string.installer_direct_confirm_message, partition),
            actions =
                persistentListOf(
                    MochiDialogAction(stringResource(android.R.string.cancel), MochiDialogActionRole.Cancel),
                    MochiDialogAction(
                        stringResource(R.string.installer_direct_confirm),
                        MochiDialogActionRole.Primary,
                    ) {
                        pendingPartition = null
                        InitBootInstallSession.startDirect(context, partition, koName, localKoUri)
                    },
                ),
        )
    }
}

/** Keep the read grant alive while the user configures the install. */
private fun persistRead(
    context: Context,
    uri: Uri,
) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/** Best-effort display name for a SAF URI. */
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
