package com.gabriel.komiunku.BackEnd

import android.graphics.BitmapFactory
import java.io.*
import java.text.Normalizer
import java.util.zip.*

// ========== ARCHIVE LIMITS ==========

internal const val MAX_PACKAGE = 8L * 1024 * 1024 * 1024
internal const val MAX_XML = 2L * 1024 * 1024

internal fun safeParts(path: String): List<String> {
    val parts = path.removeSuffix("/").split('/')
    require(parts.all { part ->
        part.length in 1..220 && part !in setOf(".", "..") &&
            part.none { it.isISOControl() || it in "\\:*?\"<>|" }
    }) { "Unsafe archive path: $path" }
    return parts
}

internal fun fileKey(name: String) = Normalizer.normalize(name, Normalizer.Form.NFC).lowercase()

internal fun InputStream.boundedCopy(out: OutputStream, limit: Long): Long {
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) { return total }
        total += n
        require(total <= limit) { "Archive exceeds size limit." }
        out.write(buffer, 0, n)
    }
}

// Check Unix file type bits before reading entries. Reject split and ZIP64 directories.
private fun checkDirectory(file: File) {
    RandomAccessFile(file, "r").use { input ->
        fun word() = java.lang.Short.reverseBytes(input.readShort()).toInt() and 65535
        fun uint() = Integer.reverseBytes(input.readInt()).toLong() and 0xffffffffL
        val end = input.length() - 22
        val start = maxOf(0L, end - 65535)
        val offset = (end downTo start).firstOrNull { i ->
            input.seek(i)
            uint() == 0x06054b50L && run { input.seek(i + 20); i + word() == end }
        } ?: error("Invalid ZIP directory.")
        input.seek(offset + 4)
        require(uint() == 0L)
        val count = word()
        require(count == word() && count in 1..12000)
        val bytes = uint()
        val position = uint()
        require(position + bytes == offset) { "Split and ZIP64 archives are unsupported." }
        input.seek(position)
        repeat(count) {
            require(uint() == 0x02014b50L)
            input.skipBytes(4)
            require(word() and 1 == 0) { "Encrypted archives are unsupported." }
            input.skipBytes(18)
            val skip = word() + word() + word()
            input.skipBytes(4)
            val type = (uint() ushr 28).toInt()
            require(type == 0 || type == 4 || type == 8) { "Links and special files are unsupported." }
            input.skipBytes(4 + skip)
        }
        require(input.filePointer == offset)
    }
}

internal fun unpack(file: File, target: File) {
    checkDirectory(file)
    check(target.mkdir())
    var budget = MAX_PACKAGE
    val seen = mutableSetOf<String>()
    val roots = mutableSetOf<String>()
    ZipFile(file).use { zip ->
        for (entry in zip.entries().asSequence()) {
            val parts = safeParts(entry.name)
            roots.add(parts.first())
            require(roots.size == 1 && seen.add(fileKey(entry.name))) { "Duplicate file or multiple manga folders." }
            if (entry.isDirectory) { require(parts.size == 1); continue }
            val name = parts.last()
            require(parts.size == 2 && (name in listOf("ComicInfo.xml", "ExportManifest.xml", "cover.webp") ||
                name.endsWith(".cbz", true))) { "Unexpected file: $name" }
            val limit = when {
                name.endsWith(".xml") -> MAX_XML
                name == "cover.webp" -> 32L shl 20
                else -> 2L shl 30
            }
            val crc = CRC32()
            val output = File(target, name)
            check(output.createNewFile())
            zip.getInputStream(entry).use { source ->
                CheckedOutputStream(output.outputStream(), crc).use {
                    budget -= source.boundedCopy(it, minOf(limit, budget))
                }
            }
            require(crc.value == entry.crc && output.length() == entry.size) { "Damaged $name" }
        }
    }
}

internal fun validatePages(dir: File) {
    var remaining = MAX_PACKAGE
    fun image(file: File) {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        require(options.outWidth > 0 && options.outHeight > 0 &&
            options.outWidth.toLong() * options.outHeight <= 100_000_000L) { "Invalid or oversized image." }
        if (file.name == "cover.webp") { require(options.outMimeType == "image/webp") }
        options.inJustDecodeBounds = false
        options.inSampleSize = 4
        checkNotNull(BitmapFactory.decodeFile(file.path, options)) { "Cannot decode image." }.recycle()
    }
    File(dir, "cover.webp").takeIf { it.exists() }?.let { image(it) }
    for (file in checkNotNull(dir.listFiles()).filter { it.extension.equals("cbz", true) }) {
        checkDirectory(file)
        ZipFile(file).use { zip ->
            val pages = CBZReader.pages(zip).map { it.name }.toSet()
            require(pages.isNotEmpty()) { "No pages in ${file.name}" }
            val seen = mutableSetOf<String>()
            for (entry in zip.entries().asSequence()) {
                safeParts(entry.name)
                require(seen.add(fileKey(entry.name)))
                if (entry.isDirectory) { continue }
                val page = entry.name in pages
                require(page || entry.name.equals("ComicInfo.xml", true)) { "Unexpected CBZ entry: ${entry.name}" }
                val tmp = File.createTempFile("page", ".tmp", dir.parentFile)
                try {
                    val crc = CRC32()
                    zip.getInputStream(entry).use { source ->
                        CheckedOutputStream(tmp.outputStream(), crc).use {
                            remaining -= source.boundedCopy(it, minOf(remaining, if (page) { 128L shl 20 } else { MAX_XML }))
                        }
                    }
                    require(crc.value == entry.crc && tmp.length() == entry.size)
                    if (page) { image(tmp) }
                } finally { tmp.delete() }
            }
        }
    }
}
