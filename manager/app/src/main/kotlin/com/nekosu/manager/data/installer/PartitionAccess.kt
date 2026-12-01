// SPDX-License-Identifier: GPL-3.0-or-later
package com.nekosu.manager.data.installer

import com.nekosu.manager.data.RootShell
import me.nekosu.aqnya.core.Ncore

/**
 * init_boot partition access for the direct-install path.
 *
 * All lookups try the NekoSU kernel module first (libjni fork + setresuid) and
 * fall back to `/system/bin/su` (Magisk/KernelSU) so a device that already has
 * some root solution can still install the image in place.
 */
internal object PartitionAccess {
    private const val DD_BLOCK_SIZE = 1_048_576L
    private const val PATH_PREFIX = "PATH=/sbin:/system/sbin:/system/bin:/system/xbin; export PATH; "

    fun currentSlotSuffix(): String? = runCatching { Ncore.slotSuffix() }.getOrNull()?.takeIf { it.isNotBlank() }

    /** The other slot on A/B devices; null on non-A/B devices. */
    fun inactiveSlotSuffix(): String? =
        when (currentSlotSuffix()) {
            "_a" -> "_b"
            "_b" -> "_a"
            else -> null
        }

    /** NekoSU control channel or an external su is enough for direct install. */
    suspend fun hasRoot(): Boolean {
        val viaKernel = runCatching { Ncore.kernelCtl(1) == 0 }.getOrDefault(false)
        if (viaKernel) return true
        return runCatching { RootShell.exec(sh("id -u"), 20L).output.trim() == "0" }.getOrDefault(false)
    }

    /**
     * Find `/dev/block/**\/init_boot<suffix>`.
     *
     * `allowSlotless` is only safe for the current slot; an inactive slot must
     * never fall back to the slotless node or it would overwrite the active
     * partition.
     */
    suspend fun findPartition(
        partition: String,
        slotSuffix: String?,
        allowSlotless: Boolean,
    ): String? {
        val slot = slotSuffix.orEmpty()
        runCatching { Ncore.findBlockDevice(partition, slot, allowSlotless) }
            .getOrNull()
            ?.let { return it }
        return runCatching { findViaShell(partition, slot, allowSlotless) }.getOrNull()
    }

    private suspend fun findViaShell(
        partition: String,
        slot: String,
        allowSlotless: Boolean,
    ): String? {
        val candidates =
            buildList {
                for (base in listOf("/dev/block/by-name", "/dev/block/bootdevice/by-name")) {
                    add("$base/$partition$slot")
                    if (allowSlotless) add("$base/$partition")
                }
            }
        val script =
            "for f in ${candidates.joinToString(" ")}; do " +
                "[ -e \"\$f\" ] && { echo \"\$f\"; exit 0; }; done; exit 1"
        val result = RootShell.exec(sh(script), 20L)
        return result.output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
    }

    /** Read a partition (or file) into [dst] as root. */
    suspend fun dumpTo(
        partition: String,
        dst: String,
    ): Boolean = copyBlock(partition, dst)

    /** Write a local file back to a partition as root. */
    suspend fun flushFrom(
        src: String,
        partition: String,
    ): Boolean = copyBlock(src, partition)

    private suspend fun copyBlock(
        src: String,
        dst: String,
    ): Boolean {
        if (runCatching { Ncore.copyBlockDevice(src, dst) }.getOrDefault(false)) return true
        return runCatching {
            RootShell.exec(
                sh("dd if=${quote(src)} of=${quote(dst)} bs=$DD_BLOCK_SIZE"),
                600L,
            ).exitCode == 0
        }.getOrDefault(false)
    }

    /** Partition capacity in bytes, or null when it cannot be queried. */
    suspend fun partitionSize(partition: String): Long? =
        runCatching {
            val result = RootShell.exec(sh("blockdev --getsize64 ${quote(partition)} 2>/dev/null"), 20L)
            if (result.exitCode == 0) result.output.trim().toLongOrNull() else null
        }.getOrNull()

    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun sh(command: String): String = PATH_PREFIX + command
}
