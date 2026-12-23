package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.roundToInt

object MangaCover {
    fun dimensions(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1.0, 360.0 / width, 540.0 / height)
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    fun preview(archive: File, name: String): Bitmap {
        val page = ZipFile(archive).use { zip ->
            CBZReader.decodePage(zip, requireNotNull(zip.getEntry(name)))
        }
        val (width, height) = dimensions(page.width, page.height)
        return Bitmap.createScaledBitmap(page, width, height, true)
    }

    fun standaloneCovers(context: Context, root: Uri): Map<String, String> =
        DocumentFile.fromTreeUri(context, root)?.findFile("Covers")?.listFiles()
            .orEmpty().associate { it.name.orEmpty() to it.uri.toString() }

    fun save(
        context: Context,
        root: Uri,
        mangaID: Long,
        mangaFolder: String?,
        existing: String?,
        preview: Bitmap,
    ): String {
        val bytes = ByteArrayOutputStream().use { output ->
            check(preview.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, output))
            output.toByteArray()
        }
        val resolver = context.contentResolver
        val target = if (existing != null) {
            Uri.parse(existing)
        } else {
            val parent = mangaFolder?.let { Uri.parse(it) }
                ?: MainFolderManager.getOrCreateDirectory(context, root, "Covers").uri
            val name = if (mangaFolder == null) "$mangaID.webp" else "cover.webp"
            checkNotNull(DocumentsContract.createDocument(resolver, parent, "image/webp", name))
        }

        fun write(data: ByteArray) {
            checkNotNull(resolver.openOutputStream(target, "wt")).use { it.write(data) }
        }

        // Keep the previous thumbnail until the provider confirms the new bytes.
        val previous = existing?.let {
            checkNotNull(resolver.openInputStream(target)).use { it.readBytes() }
        }
        try {
            write(bytes)
            checkNotNull(resolver.openInputStream(target)).use {
                check(it.readBytes().contentEquals(bytes))
            }
        } catch (failure: Exception) {
            try {
                if (previous != null) {
                    write(previous)
                } else {
                    DocumentsContract.deleteDocument(resolver, target)
                }
            } catch (rollback: Exception) {
                failure.addSuppressed(rollback)
            }
            throw failure
        }
        return target.toString()
    }
}
