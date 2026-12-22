package me.aqnya.nekosu.ui.mochi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** UI-layer icon cache; keeps Compose image types out of the data layer. */
object AppIcons {
    private const val ICON_PX = 144

    private val cache =
        object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
            override fun sizeOf(
                key: String,
                value: ImageBitmap,
            ): Int = value.width * value.height * 4
        }

    fun cached(packageName: String): ImageBitmap? = cache.get(packageName)

    suspend fun load(
        context: Context,
        packageName: String,
    ): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(packageName).toImageBitmap(ICON_PX)
            }.getOrNull()?.also { cache.put(packageName, it) }
        }
    }

    private fun Drawable.toImageBitmap(sizePx: Int): ImageBitmap {
        val original = bounds
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        setBounds(0, 0, sizePx, sizePx)
        draw(Canvas(bitmap))
        bounds = original
        return bitmap.asImageBitmap()
    }
}
