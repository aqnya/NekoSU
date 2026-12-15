package me.aqnya.nekosu.ui.miuix

import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.aqnya.nekosu.R
import me.aqnya.nekosu.data.Reboot
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiuixRebootMenu() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    val pm = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager? }
    val targets =
        remember {
            @Suppress("DEPRECATION")
            Reboot.targets(pm?.isRebootingUserspaceSupported == true)
        }

    IconButton(onClick = { expanded = true }) {
        Icon(
            imageVector = MiuixIcons.Refresh,
            contentDescription = stringResource(R.string.reboot_menu_title),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
    if (expanded) {
        OverlayDialog(
            show = true,
            title = stringResource(R.string.reboot_menu_title),
            onDismissRequest = { expanded = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                targets.forEach { target ->
                    TextButton(
                        text = stringResource(target.labelRes),
                        onClick = {
                            expanded = false
                            scope.launch { Reboot.perform(target) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
