package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

// ========== READERS ==========

object CBZReader {
    // ========== CONSTANTS ==========

    private const val COVER_WIDTH = 360
    private const val COVER_HEIGHT = 540

    private val supportedExtensions =
        setOf(
            "jpg",
            "jpeg",
            "png",
            "webp",
        )

    // ========== QUERIES ==========

    fun getCover(
        context: Context,
        fileUri: Uri,
        coverUri: Uri? = null,
    ): Bitmap? {
        if (coverUri != null) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(coverUri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    bounds.inJustDecodeBounds = false
                    bounds.inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight)
                    context.contentResolver.openInputStream(coverUri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)?.let { image -> return image }
                    }
                }
            } catch (exception: Exception) {
                android.util.Log.w("CBZReader", "Falling back to first chapter", exception)
            }
        }
        val options = BitmapFactory.Options()

        options.inJustDecodeBounds = true

        decodeFirstImage(context, fileUri, options)

        if (options.outWidth <= 0 || options.outHeight <= 0) {
            return null
        }

        options.inSampleSize =
            calculateSampleSize(
                options.outWidth,
                options.outHeight,
            )

        options.inJustDecodeBounds = false

        return decodeFirstImage(context, fileUri, options)
    }

    fun pages(archive: ZipFile): List<ZipEntry> =
        archive
            .entries()
            .asSequence()
            .filter { entry ->
                !entry.isDirectory && !entry.name.startsWith("__MACOSX/") &&
                    !entry.name.substringAfterLast('/').startsWith(".") &&
                    entry.name.substringAfterLast('.', "").lowercase() in supportedExtensions
            }.toList()

    fun decodePage(
        archive: ZipFile,
        entry: ZipEntry,
    ): Bitmap {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        archive.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0) { "Invalid page image." }
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2560) {
            options.inSampleSize *= 2
        }
        return archive.getInputStream(entry).use {
            BitmapFactory.decodeStream(it, null, options) ?: error("Unable to decode page.")
        }
    }

    // ========== HELPERS ==========

    private fun decodeFirstImage(
        context: Context,
        fileUri: Uri,
        options: BitmapFactory.Options,
    ): Bitmap? {
        val inputStream =
            context.contentResolver
                .openInputStream(fileUri) ?: return null

        ZipInputStream(inputStream.buffered()).use { archive ->

            while (true) {
                val entry = archive.nextEntry ?: break

                if (entry.isDirectory) {
                    continue
                }

                val extension =
                    entry.name
                        .substringAfterLast('.', "")
                        .lowercase()

                if (extension in supportedExtensions) {
                    return BitmapFactory.decodeStream(
                        archive,
                        null,
                        options,
                    )
                }
            }
        }

        return null
    }

    private fun calculateSampleSize(
        width: Int,
        height: Int,
    ): Int {
        var sampleSize = 1

        while (
            width / (sampleSize * 2) >= COVER_WIDTH &&
            height / (sampleSize * 2) >= COVER_HEIGHT
        ) {
            sampleSize *= 2
        }

        return sampleSize
    }
}
