package me.aqnya.nekosu.data.installer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log

private const val TAG = "NekoSU/InitBoot"

/** Helpers for resolving and retaining access to user-selected installer files. */
object InitBootFiles {
    fun persistRead(
        context: Context,
        uri: Uri,
    ) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            Log.w(TAG, "cannot keep read access to $uri across reboots", e)
        }
    }

    fun displayName(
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
}
