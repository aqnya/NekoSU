package me.aqnya.nekosu.data.registry

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Disk + memory cache for registry module icons. The UI layer only converts the result. */
object RepoIcons {
    private const val TAG = "NekoSU/RepoIcon"

    private const val TARGET_PX = 160

    private val memory =
        object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
            override fun sizeOf(
                key: String,
                value: Bitmap,
            ): Int = value.byteCount
        }

    suspend fun load(
        url: String,
        dir: File,
    ): Bitmap? {
        memory.get(url)?.let { return it }
        val file = File(dir, cacheName(url))
        if (!file.isFile) {
            try {
                dir.mkdirs()
                download(url, file)
            } catch (e: Exception) {
                // load() falls back to the placeholder letter; keep the reason in the log.
                Log.w(TAG, "icon download failed url=$url", e)
            }
        }
        val bitmap = runCatching { decode(file) }.getOrNull() ?: return null
        memory.put(url, bitmap)
        return bitmap
    }

    private fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_PX) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun download(
        url: String,
        target: File,
    ) {
        val connection =
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "NekoSU-Manager")
            }
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            val temp = File(target.absolutePath + ".part")
            connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun cacheName(url: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
