package com.gabriel.komiunku.BackEnd

import android.content.Context
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipFile

// ========== CONTENT IDENTITY ==========

internal object ChapterHash {
    fun calculate(zip: ZipFile): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        val pages = CBZReader.pages(zip)
        require(pages.isNotEmpty())
        for (page in pages) {
            digest.update(ByteBuffer.allocate(8).putLong(page.size).array())
            zip.getInputStream(page).use { input ->
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) { break }
                    digest.update(buffer, 0, count)
                    total += count
                }
                check(total == page.size)
            }
        }
        return "v1:" + digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun read(
        context: Context, file: ComicLibrary.Child, force: Boolean, verifyImages: Boolean = false,
    ): String? {
        val cache = context.getSharedPreferences("page-hash-v1", Context.MODE_PRIVATE)
        val key = file.uri.toString()
        val stamp = "${file.modified}:${file.size}:"
        val cached = cache.getString(key, null)
        if (!verifyImages && !force && file.modified > 0 && file.size > 0 && cached?.startsWith(stamp) == true) {
            return cached.removePrefix(stamp)
        }
        return try {
            val temp = java.io.File.createTempFile("chapter", ".zip", context.cacheDir)
            try {
                checkNotNull(context.contentResolver.openInputStream(file.uri)).use { input ->
                    temp.outputStream().use { input.copyTo(it) }
                }
                ZipFile(temp).use { archive ->
                    if (verifyImages) {
                        for (page in CBZReader.pages(archive)) {
                            archive.getInputStream(page).use { stream ->
                                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
                                require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid page image." }
                            }
                        }
                    }
                    calculate(archive)
                }.also {
                    cache.edit().putString(key, stamp + it).apply()
                }
            } finally {
                temp.delete()
            }
        } catch (failure: Exception) {
            android.util.Log.w("ChapterHash", "Cannot fingerprint $key", failure)
            null
        }
    }
}
