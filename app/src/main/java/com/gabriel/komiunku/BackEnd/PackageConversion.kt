package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract as Docs
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONObject

// ========== STANDALONE CONVERSION ==========

internal class PackageConversion(private val context: Context, private val root: Uri) {
    var warning: String? = null
        private set

    private val resolver = context.contentResolver
    private val journal = context.getSharedPreferences("converted-books", Context.MODE_PRIVATE)
    private val repository = MangaRepository(context)

    fun convert(
        id: Long, source: String, parent: Uri, title: String, aliases: List<String>,
        tags: Set<String>, cover: String?, preview: Bitmap?, transform: (ByteArray) -> ByteArray,
    ): LibraryBook {
        val files = ComicLibrary.children(context, parent)
        check(files.none { it.folder && it.name.endsWith(" [$id]") }) {
            "A package for this ID already exists. Refresh the library first."
        }
        val original = files.single { it.uri.toString() == source }
        check(repository.registeredID(source) == id)
        requireCapability(parent, Docs.Document.FLAG_DIR_SUPPORTS_CREATE)
        val safe = title.map { if (it in "/\\:*?\"<>|" || it.isISOControl()) { '_' } else { it } }
            .joinToString("").take(48).trim(' ', '.').ifEmpty { "Manga" }
        val name = "$safe [$id]"
        check(files.none { it.name.equals(name, true) }) { "A package already exists. Refresh first." }
        val token = UUID.randomUUID().toString()
        val record = JSONObject().put("id", id).put("token", token).put("root", root.toString())
            .put("parent", parent.toString()).put("name", name)
        fun persist() {
            check(journal.edit().putString(source, record.toString()).commit())
        }
        persist()
        val stage = create(parent, Docs.Document.MIME_TYPE_DIR, ".komi-stage-$token")
        requireCapability(stage, Docs.Document.FLAG_SUPPORTS_RENAME)
        val cbz = create(stage, "application/octet-stream", "Chapter 1.cbz")
        val signature = copyVerified(original.uri, cbz)
        val template = """
            <ComicInfo><Chapters><Chapter ID="1" Number="1" File="Chapter 1.cbz"/></Chapters>
            <ConversionID>$token</ConversionID></ComicInfo>
        """.trimIndent().encodeToByteArray()
        val names = ComicInfoManager.rewriteNames(template, title, aliases)
        val xml = transform(ComicInfoManager.rewriteTags(names, tags))
        val target = create(stage, "text/xml", "ComicInfo.xml")
        checkNotNull(resolver.openOutputStream(target, "wt")).use { it.write(xml) }
        check(checkNotNull(resolver.openInputStream(target)).use { it.readBytes() }.contentEquals(xml))
        if (preview != null) {
            MangaCover.save(context, root, id, stage.toString(), null, preview)
        } else if (cover != null) {
            copyVerified(Uri.parse(cover), create(stage, "image/webp", "cover.webp"))
        } else {
            CBZReader.getCover(context, cbz)?.let {
                MangaCover.save(context, root, id, stage.toString(), null, it)
            }
        }
        check(ComicLibrary.reload(context, stage).chapters.single().id == 1)
        record.put("digest", signature)
        persist()
        val published = checkNotNull(Docs.renameDocument(resolver, stage, name))
        record.put("published", published.toString())
        persist()
        val book = ComicLibrary.reload(context, published)
        check(book.folderID == id && digest(Uri.parse(book.chapters.single().location)) == signature)
        repository.getOrRegisterManga(book, id, source)
        retire(source, signature, id)
        return book
    }

    // ========== RECOVERY ==========

    private fun requireCapability(uri: Uri, flag: Int) {
        val flags = arrayOf(Docs.Document.COLUMN_FLAGS)
        check(resolver.query(uri, flags, null, null, null)?.use {
            it.moveToFirst() && it.getInt(0) and flag != 0
        } == true) { "Storage must support folder creation and rename." }
    }

    private fun retire(source: String, signature: String, id: Long): Boolean {
        val uri = Uri.parse(source)
        warning = "Package saved. Original CBZ retained. Refresh the library to retry backup."
        return try {
            if (digest(uri) != signature) { return false }
            val backup = "Original [$id].cbz.bak"
            if (Docs.renameDocument(resolver, uri, backup) == null) { return false }
            warning = null
            journal.edit().remove(source).apply()
            true
        } catch (failure: Exception) {
            android.util.Log.w("PackageConversion", "Original retained. Backup rename pending.", failure)
            false
        }
    }

    // Pending originals stay recoverable even if a provider refuses the backup rename.
    fun reconcile(books: List<LibraryBook>): List<LibraryBook> {
        val hidden = mutableSetOf<String>()
        for ((source, value) in journal.all) {
            val record = JSONObject(value as String)
            if (record.getString("root") != root.toString() || !record.has("digest")) { continue }
            val id = record.getLong("id")
            val candidates = books.filter { it.folderID == id }
            if (books.none { it.location == source } && candidates.any { repository.registeredID(it.location) == id }) {
                journal.edit().remove(source).apply()
                continue
            }
            val book = candidates.singleOrNull { candidate ->
                val xml = Uri.parse(candidate.comicInfoLocation)
                val text = checkNotNull(resolver.openInputStream(xml)).bufferedReader().use { it.readText() }
                ComicInfoManager.parseRoot(text).getElementsByTagName("ConversionID")
                    .item(0)?.textContent == record.getString("token")
            } ?: continue
            if (repository.registeredID(source) == id) {
                check(digest(Uri.parse(book.chapters.single().location)) == record.getString("digest"))
                repository.getOrRegisterManga(book, id, source)
            }
            if (repository.registeredID(book.location) == id && books.any { it.location == source }) {
                val signature = record.getString("digest")
                if (digest(Uri.parse(source)) == signature) {
                    retire(source, signature, id)
                    hidden.add(source)
                }
            }
        }
        return books.filterNot { it.location in hidden }
    }

    private fun create(folder: Uri, type: String, name: String): Uri {
        val uri = checkNotNull(Docs.createDocument(resolver, folder, type, name))
        check(ComicLibrary.children(context, folder).any { it.uri == uri && it.name == name }) {
            "Storage provider changed the requested filename."
        }
        return uri
    }

    private fun copyVerified(source: Uri, target: Uri): String {
        val hash = checkNotNull(resolver.openOutputStream(target, "wt")).use { digest(source, it) }
        check(digest(target) == hash) { "Copied file failed verification." }
        return hash
    }

    private fun digest(uri: Uri, output: OutputStream? = null): String {
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var size = 0L
        checkNotNull(resolver.openInputStream(uri)).use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) { break }
                sha.update(buffer, 0, count)
                output?.write(buffer, 0, count)
                size += count
            }
        }
        return "$size:" + sha.digest().joinToString("") { "%02x".format(it) }
    }
}
