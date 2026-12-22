package me.aqnya.nekosu.ui.mochi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.aqnya.nekosu.data.registry.RepoIcons
import ui.feice.mochi.basic.Text
import ui.feice.mochi.theme.MochiTheme
import java.io.File

@Composable
fun RepoIcon(
    url: String?,
    name: String,
    dir: File,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, url) {
        value =
            url?.let {
                withContext(Dispatchers.IO) { RepoIcons.load(it, dir) }?.asImageBitmap()
            }
    }
    val shape = RoundedCornerShape(size * 0.24f)
    val cs = MochiTheme.colorScheme
    val loaded = bitmap
    if (loaded != null) {
        Image(
            loaded,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Box(
            modifier
                .size(size)
                .clip(shape)
                .background(cs.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.trim().take(1).ifBlank { "?" },
                style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                color = cs.primary,
            )
        }
    }
}
