// SPDX-License-Identifier: GPL-3.0-or-later
package com.nekosu.manager.data.installer

import android.system.Os

/**
 * KMI discovery for the bundled `assets/ko/*_nksu.ko` modules.
 *
 * The KMI name is derived from the running kernel release (`6.1.75-android14-…`
 * -> `android14-6.1`), never from the userspace Android version: custom kernels
 * without the `-androidNN` marker fall back to matching only the kernel version,
 * and finally to the first bundled module.
 */
internal object InstallerKernelInfo {
    private val ANDROID_TAG = Regex("-android(\\d+)")

    fun kernelRelease(): String? =
        runCatching { Os.uname().release }.getOrNull()?.takeIf { it.isNotBlank() }

    fun kernelVersion(): String? {
        val release = kernelRelease() ?: return null
        val parts = release.split('.', limit = 3)
        val major = parts.getOrNull(0)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: return null
        return "$major.$minor"
    }

    fun currentKmi(): String? {
        val release = kernelRelease() ?: return null
        val android = ANDROID_TAG.find(release)?.groupValues?.getOrNull(1) ?: return null
        val version = kernelVersion() ?: return null
        return "android$android-$version"
    }

    fun kmiOf(koName: String): String = koName.removeSuffix("_nksu.ko")

    fun matchKo(
        candidates: List<String>,
        kmi: String?,
    ): String? {
        if (candidates.isEmpty()) return null
        if (kmi != null) {
            candidates.firstOrNull { kmiOf(it) == kmi }?.let { return it }
        }
        val version = kernelVersion()
        if (version != null) {
            candidates.firstOrNull { kmiOf(it).endsWith("-$version") }?.let { return it }
        }
        return candidates.first()
    }
}
