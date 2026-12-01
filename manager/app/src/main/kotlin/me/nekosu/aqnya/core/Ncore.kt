// SPDX-License-Identifier: GPL-3.0-or-later
package me.nekosu.aqnya.core

import android.util.Log
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/**
 * Loader for [Ncore], the Rust `libjni.so` bridge.
 *
 * The manager's runtime control channel uses `com.nekosu.manager.neko.NekoNative`
 * (libneko.so); this library is only needed by the init_boot installer for the
 * boot-image patcher and the partition helpers. Loading is lazy so devices with
 * an unsupported ABI simply lose the installer instead of crashing the app.
 */
object NcoreLoader {
    private const val TAG = "ncore_loader"

    @Volatile
    private var loaded = false

    val isLoaded: Boolean
        get() = loaded

    @Synchronized
    fun init(): Boolean {
        if (loaded) return true
        return try {
            System.loadLibrary("jni")
            loaded = true
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load libjni.so: ${e.message}")
            false
        }
    }
}

/**
 * Minimal Kotlin surface over `neko/jni` (libjni.so).
 *
 * JNI symbols live in `Java_me_nekosu_aqnya_core_Ncore_*`; the class package and
 * the external function names below must not be renamed (R8 keeps this class).
 * Everything runs on one background thread because the Rust side is not
 * re-entrant per call, and exceptions are rethrown to the caller.
 */
object Ncore {
    private val onJniThread: ThreadLocal<Boolean> = ThreadLocal.withInitial<Boolean> { false }

    private val executor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(
                {
                    onJniThread.set(true)
                    runnable.run()
                },
                "ncore-jni",
            ).apply { isDaemon = true }
        }

    private fun <T> runJni(block: () -> T): T {
        if (!NcoreLoader.init()) throw IllegalStateException("libjni.so is unavailable")
        if (onJniThread.get() == true) return block()
        return try {
            executor.submit(block).get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    private external fun patchBoot(
        imagePath: String,
        modulePath: String,
        initPath: String,
        outputPath: String,
    ): String?

    private external fun ctl(value: Int): Int

    private external fun getSlotSuffix(): String?

    private external fun findBlock(
        partition: String,
        slotSuffix: String,
        allowSlotless: Boolean,
    ): String?

    private external fun writeBlock(
        srcPath: String,
        dstPath: String,
    ): Boolean

    /**
     * Patch [imagePath] with the first-stage init wrapper and [modulePath], and
     * write the result to [outputPath]. Returns null on success, otherwise the
     * native error message.
     */
    fun applyInitBootPatch(
        imagePath: String,
        modulePath: String,
        initPath: String,
        outputPath: String,
    ): String? = runJni { patchBoot(imagePath, modulePath, initPath, outputPath) }

    /** 0 when the NekoSU control channel is attached, -1 otherwise. */
    fun kernelCtl(value: Int): Int = runJni { ctl(value) }

    /** `ro.boot.slot_suffix` (e.g. `_a`), or null on non-A/B devices. */
    fun slotSuffix(): String? = runJni { getSlotSuffix() }

    /** Resolve a partition by-name node through the kernel module. */
    fun findBlockDevice(
        partition: String,
        slotSuffix: String,
        allowSlotless: Boolean,
    ): String? = runJni { findBlock(partition, slotSuffix, allowSlotless) }

    /** Copy a file/partition to another path as root (fork + setresuid). */
    fun copyBlockDevice(
        srcPath: String,
        dstPath: String,
    ): Boolean = runJni { writeBlock(srcPath, dstPath) }
}
