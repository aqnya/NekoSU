// SPDX-License-Identifier: GPL-3.0-or-later
package com.nekosu.manager.data.installer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.nekosu.aqnya.core.Ncore
import java.io.File
import kotlin.random.Random

/**
 * init_boot installer.
 *
 * Only the `init_boot` partition is supported (Android 13+ layout): the image's
 * ramdisk gets the bundled first-stage init wrapper as `/init`, the original
 * init as `/init.real`, and `nksu.ko` as `/nksu.ko`. The wrapper loads the
 * module and hands over to the original init.
 *
 * Two paths:
 * - [installImage] patches a user-selected `init_boot.img` and exports it to
 *   Download; the user flashes it with fastboot. No root required.
 * - [installDirect] dumps the live (or inactive) `init_boot` partition, patches
 *   it, and writes it back with rollback on failure. Requires root.
 */
object InitBootInstaller {
    /** Bundled first-stage init wrapper; CMake packages it as libinit.so. */
    private const val INIT_LIB_NAME = "libinit.so"

    /** CI stages one `androidNN-x.y_nksu.ko` per KMI under assets/ko. */
    private const val KO_ASSET_DIR = "ko"

    private const val SOURCE_IMAGE_NAME = "init_boot.source.img"
    private const val LOCAL_KO_NAME = "local_nksu.ko"

    private const val OUTPUT_PREFIX = "nekosu_"
    private const val OUTPUT_SUFFIX = "_init_boot.img"
    private const val RANDOM_TOKEN_LENGTH = 8
    private const val RANDOM_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    /** Local install/output directory; cleared per run where possible. */
    fun installDir(context: Context): File = File(context.filesDir, "initboot-install").apply { mkdirs() }

    /** The init wrapper extracted by PackageManager next to the APK's native libs. */
    fun initPath(context: Context): File = File(context.applicationInfo.nativeLibraryDir, INIT_LIB_NAME)

    /** Bundled LKMs, e.g. `android14-6.1_nksu.ko`. */
    fun koCandidates(context: Context): List<String> =
        (context.assets.list(KO_ASSET_DIR) ?: emptyArray())
            .filter { it.endsWith("_nksu.ko") }
            .sorted()

    /** Best bundled LKM for the running kernel, or null when none is packaged. */
    fun autoKo(context: Context): String? =
        InstallerKernelInfo.matchKo(koCandidates(context), InstallerKernelInfo.currentKmi())

    fun newOutputImageName(): String = "$OUTPUT_PREFIX${randomToken()}$OUTPUT_SUFFIX"

    /**
     * Patch [imageUri] and export the result to Download.
     *
     * @return the exported file path (for display).
     */
    suspend fun installImage(
        context: Context,
        imageUri: Uri,
        koName: String?,
        koUri: Uri?,
        onOutput: (String) -> Unit,
    ): String =
        withContext(Dispatchers.IO) {
            val dir = installDir(context)
            val staged = stageImage(context, imageUri)
            val output = File(dir, newOutputImageName())
            var koFile: File? = null
            try {
                val init = requireInit(context)
                koFile = requireKo(context, koName, koUri)
                onOutput("Patching init_boot image…")

                output.delete()
                val error =
                    Ncore.applyInitBootPatch(
                        imagePath = staged.absolutePath,
                        modulePath = koFile.absolutePath,
                        initPath = init.absolutePath,
                        outputPath = output.absolutePath,
                    )
                if (!error.isNullOrBlank()) throw IllegalStateException(error)
                if (!output.isFile || output.length() == 0L) {
                    throw IllegalStateException("the patcher produced no output image")
                }

                onOutput("Exporting ${output.name}…")
                val exported = exportToDownload(context, output)
                onOutput("Exported to ${exported.absolutePath}")
                output.delete()
                exported.absolutePath
            } finally {
                staged.delete()
                output.delete()
                koFile?.delete()
            }
        }

    /**
     * Dump [partition], patch it, and write it back. The original dump is kept
     * until the write succeeds so a failed flash can be rolled back.
     */
    suspend fun installDirect(
        context: Context,
        partition: String,
        koName: String?,
        koUri: Uri?,
        onOutput: (String) -> Unit,
    ) =
        withContext(Dispatchers.IO) {
            require(partition.isNotBlank()) { "no init_boot partition was detected" }
            val dir = installDir(context)
            var koFile: File? = null
            val source = File(dir, SOURCE_IMAGE_NAME).apply { delete() }
            val patched = File(dir, SOURCE_IMAGE_NAME + ".new").apply { delete() }
            source.createNewFile()
            try {
                val init = requireInit(context)
                koFile = requireKo(context, koName, koUri)

                onOutput("Dumping $partition…")
                if (!PartitionAccess.dumpTo(partition, source.absolutePath) || source.length() == 0L) {
                    throw IllegalStateException("could not read $partition")
                }

                onOutput("Patching init_boot…")
                val error =
                    Ncore.applyInitBootPatch(
                        imagePath = source.absolutePath,
                        modulePath = koFile.absolutePath,
                        initPath = init.absolutePath,
                        outputPath = patched.absolutePath,
                    )
                if (!error.isNullOrBlank()) throw IllegalStateException(error)
                if (!patched.isFile || patched.length() == 0L) {
                    throw IllegalStateException("the patcher produced no output image")
                }

                val capacity = PartitionAccess.partitionSize(partition)
                if (capacity != null && patched.length() > capacity) {
                    patched.delete()
                    throw IllegalStateException("patched image is larger than $partition ($capacity bytes)")
                }

                onOutput("Writing $partition…")
                if (!PartitionAccess.flushFrom(patched.absolutePath, partition)) {
                    onOutput("Write failed; restoring the original image…")
                    PartitionAccess.flushFrom(source.absolutePath, partition)
                    patched.delete()
                    throw IllegalStateException("could not write $partition (original restored)")
                }
                patched.delete()
                onOutput("Installed to $partition")
            } finally {
                source.delete()
                patched.delete()
                koFile?.delete()
            }
        }

    private fun requireInit(context: Context): File {
        val init = initPath(context)
        if (!init.isFile) throw IllegalStateException("bundled init wrapper is missing: ${init.absolutePath}")
        return init
    }

    private fun stageImage(
        context: Context,
        uri: Uri,
    ): File {
        val out = File(installDir(context), "init_boot.target.img")
        out.delete()
        val copied =
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                } != null
            }.getOrElse { e ->
                out.delete()
                throw IllegalStateException("could not read the selected image: ${e.message}", e)
            }
        if (!copied || out.length() == 0L) {
            out.delete()
            throw IllegalStateException("could not read the selected image")
        }
        return out
    }

    /**
     * Resolve the LKM to inject: a user-picked local `.ko` if provided, otherwise
     * the bundled asset selected by KMI.
     */
    private fun requireKo(
        context: Context,
        koName: String?,
        koUri: Uri?,
    ): File {
        val dir = installDir(context)
        if (koUri != null) {
            val out = File(dir, LOCAL_KO_NAME).apply { delete() }
            context.contentResolver.openInputStream(koUri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("could not read the selected kernel module")
            if (out.length() == 0L) {
                out.delete()
                throw IllegalStateException("the selected kernel module is empty")
            }
            return out
        }

        val name =
            koName ?: throw IllegalStateException(
                "no kernel module was selected; pick a local .ko or install a build with bundled modules",
            )
        val out = File(dir, name).apply { delete() }
        val asset = "$KO_ASSET_DIR/$name"
        runCatching {
            context.assets.open(asset).use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
        }.getOrElse { e ->
            out.delete()
            throw IllegalStateException("could not read bundled module $asset: ${e.message}", e)
        }
        if (out.length() == 0L) {
            out.delete()
            throw IllegalStateException("bundled module $asset is empty")
        }
        return out
    }

    /** Publish the patched image to Download through MediaStore. */
    private fun exportToDownload(
        context: Context,
        source: File,
    ): File {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(collection, values)
                ?: throw IllegalStateException("could not create a Download entry")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("could not open the Download entry")
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            source.name,
        )
    }

    private fun randomToken(): String =
        (1..RANDOM_TOKEN_LENGTH)
            .map { RANDOM_ALPHABET[Random.nextInt(RANDOM_ALPHABET.length)] }
            .joinToString("")
}
