package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import com.gabriel.komiunku.BackEnd.Database.*
import com.gabriel.komiunku.settings.AppSettings
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject

// ========== PACKAGE INVENTORY ==========

internal data class BinItem(
    val id: Long, val title: String, val location: String, val parent: String,
    val name: String, val book: LibraryBook?, val size: Long, val pending: Boolean = false,
    val missing: Boolean = false,
)

internal data class PackageFiles(
    val folder: Uri, val name: String, val parent: Uri, val files: List<ComicLibrary.Child>,
    val xml: ByteArray, val loose: Boolean, val shared: Boolean,
)

internal class BinOperations(val context: Context, val root: Uri) {
    val repo = MangaRepository(context)
    val db = DatabaseManager.getInstance(context).writableDatabase
    val resolver = context.contentResolver
    val journal = MergeJournal(context, root)
    val library = MainFolderManager.getOrCreateCBZDirectory(context, root).uri
    val trash by lazy { MainFolderManager.getOrCreateDirectory(context, root, "Trash").uri }
    private val prefs = context.getSharedPreferences("bin-v1", 0)

    fun children(folder: Uri) = ComicLibrary.children(context, folder)
    fun read(uri: Uri) = checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() }

    private fun locate(uri: Uri, folder: Uri = library): Pair<Uri, String>? {
        val entries = children(folder)
        entries.firstOrNull { it.uri == uri }?.let { return folder to it.name }
        for (child in entries.filter { it.folder && !it.name.startsWith(".komi-stage-") }) {
            locate(uri, child.uri)?.let { return it }
        }
        return null
    }

    fun inventory(id: Long, bin: BinItem? = null): PackageFiles {
        val uri = Uri.parse(bin?.location ?: checkNotNull(repo.location(id)))
        val (parent, name) = when {
            bin != null -> trash to children(trash).single { it.uri == uri && it.folder }.name
            uri == library -> library to "Manga [$id]"
            else -> checkNotNull(locate(uri)) { "Manga moved. Refresh first." }
        }
        val loose = uri != library && children(parent).single { it.uri == uri }.folder.not()
        if (loose) {
            val file = children(parent).single { it.uri == uri }
            val cover = MangaCover.standaloneCovers(context, root)["$id.webp"]
            val files = mutableListOf(file)
            if (cover != null) {
                val covers = MainFolderManager.getOrCreateDirectory(context, root, "Covers")
                files.add(children(covers.uri).single { it.uri.toString() == cover })
            }
            val base = """<ComicInfo><Chapters><Chapter ID="1" Number="1" File="Chapter 1.cbz"/></Chapters></ComicInfo>"""
            val title = repo.getOfficialNames().getValue(id)
            val names = ComicInfoManager.rewriteNames(base.toByteArray(), title, repo.getAlternativeNames(id))
            return PackageFiles(uri, "${name.dropLast(4)} [$id]", parent, files,
                ComicInfoManager.rewriteTags(names, repo.getTagsByManga()[id].orEmpty()), true, false)
        }
        val book = ComicLibrary.reload(context, uri)
        val all = children(uri)
        val owned = book.chapters.map { it.location } + listOfNotNull(book.cover, book.comicInfoLocation)
        val files = all.filter { !it.folder && it.uri.toString() in owned }
        check(files.size == owned.size)
        val xml = read(Uri.parse(book.comicInfoLocation))
        val parsed = ComicLibrary.parse(xml.decodeToString(), files.associate { it.name to it.uri.toString() })
        check(parsed?.chapters?.size == book.chapters.size) { "Repair the chapter filenames first." }
        val shared = files.size != all.size || uri == library
        check(bin == null || !shared) { "Unexpected files in bin package." }
        return PackageFiles(uri, name, parent, files, xml, false, shared)
    }

    fun snapshot(input: PackageFiles, dir: File) {
        check(dir.mkdirs() || dir.isDirectory)
        File(dir, "ComicInfo.xml").writeBytes(input.xml)
        for (file in input.files) {
            if (file.name.equals("ComicInfo.xml", true)) { continue }
            val name = when {
                file.name.endsWith(".webp", true) -> "cover.webp"
                input.loose -> "Chapter 1.cbz"
                else -> file.name
            }
            check(File(name).name == name && name !in listOf(".", ".."))
            val target = File(dir, name)
            check(target.createNewFile())
            checkNotNull(resolver.openInputStream(file.uri)).use { source ->
                target.outputStream().use { source.copyTo(it) }
            }
        }
    }

    fun hold(input: PackageFiles, hashes: Map<Uri, String>) {
        for (file in input.files) {
            val parent = when {
                !input.loose -> input.folder
                file.uri == input.folder -> input.parent
                else -> MainFolderManager.getOrCreateDirectory(context, root, "Covers").uri
            }
            journal.hold(parent, file, hashes.getValue(file.uri))
        }
    }

    fun install(folder: Uri, dir: File): LibraryBook {
        for (file in checkNotNull(dir.listFiles())) {
            val type = when (file.extension.lowercase()) {
                "xml" -> "text/xml"
                "webp" -> "image/webp"
                else -> "application/octet-stream"
            }
            val target = journal.create(folder, file.name, type)
            checkNotNull(resolver.openOutputStream(target, "wt")).use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            check(journal.signature(target) == file.fileHash())
        }
        return ComicLibrary.reload(context, folder, false).also { book ->
            check(book.chapters.all { it.hash != null }) { "Unreadable chapter." }
        }
    }

    // ========== RELOCATION ==========

    fun commit(action: () -> Unit) {
        check(AppSettings.getMainFolder(context) == root)
        check(!repo.mergeCommitted(journal.token))
        db.beginTransaction()
        try {
            action()
            db.execSQL("INSERT INTO CompletedMerge VALUES (?)", arrayOf(journal.token))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun move(id: Long, restore: BinItem? = null, alternate: Boolean = false) {
        val input = inventory(id, restore)
        val hashes = input.files.associate { it.uri to journal.signature(it.uri) }
        val parent = when {
            restore == null -> trash
            alternate -> library
            else -> Uri.parse(restore.parent)
        }
        val existing = children(parent)
        var name = restore?.name ?: "${input.name.take(80)} - $id"
        if (alternate) {
            var n = 1
            val title = checkNotNull(restore).name.substringBeforeLast(" [").take(60)
            do {
                val suffix = if (n == 1) { "" } else { " $n" }
                name = "$title (Restored$suffix) [$id]"
                n++
            } while (existing.any { it.name.equals(name, true) })
        }
        check(existing.none { it.name.equals(name, true) }) { "Folder already exists. Use Restore to CBZFiles." }
        val work = File(context.cacheDir, journal.token)
        try {
            snapshot(input, work)
            val folder = journal.create(parent, name, Docs.Document.MIME_TYPE_DIR)
            val book = install(folder, work)
            hold(input, hashes)
            journal.ready(null, input.folder.toString().takeUnless { input.loose || input.shared })
            commit {
                val key = arrayOf(id.toString(), input.folder.toString())
                val values = android.content.ContentValues().apply {
                    put("IsTrashed", if (restore == null) { 1 } else { 0 })
                    put("OriginalLocation", input.folder.toString().takeIf { restore == null })
                    put("OriginalParentUri", input.parent.toString().takeIf { restore == null })
                    put("OriginalFolderName", input.name.takeIf { restore == null })
                    put("MangaFileLocation", book.location)
                }
                val old = if (restore == null) { 0 } else { 1 }
                check(db.update("Manga", values, "MangaID=? AND MangaFileLocation=? AND IsTrashed=$old", key) == 1)
                for (chapter in book.chapters) {
                    val path = android.content.ContentValues().apply { put("ChapterFileLocation", chapter.location) }
                    check(db.update("MangaChapter", path, "MangaID=? AND ChapterID=?",
                        arrayOf(id.toString(), chapter.id.toString())) == 1)
                }
            }
        } finally {
            work.deleteRecursively()
            journal.recover()
        }
    }

    // ========== REVIEW AND PURGE ==========

    // Match external moves by the complete chapter identity, never just the folder name.
    fun reconcile(active: List<LibraryBook>) {
        val base = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, root) ?: return
        val existing = base.findFile("Trash")
        val folders = existing?.let { children(it.uri).filter { f -> f.folder } }.orEmpty()
        val pending = prefs.all.filterKeys { it.startsWith("$root/") }.values.map {
            JSONObject(it as String).getString("path")
        }
        val external = folders.filter {
            it.uri.toString() !in pending && repo.registeredID(it.uri.toString()) == null
        }.mapNotNull { folder ->
            runCatching { ComicLibrary.reload(context, folder.uri) }.getOrNull()
        }
        val candidates = active + external
        val rows = mutableListOf<Triple<Long, String, Boolean>>()
        db.rawQuery("SELECT MangaID,MangaFileLocation,IsTrashed FROM Manga", null).use { cursor ->
            while (cursor.moveToNext()) {
                val uri = Uri.parse(cursor.getString(1))
                if (uri.authority == root.authority && runCatching { Docs.getTreeDocumentId(uri) }.getOrNull() ==
                    Docs.getTreeDocumentId(root)) {
                    rows.add(Triple(cursor.getLong(0), uri.toString(), cursor.getInt(2) == 1))
                }
            }
        }
        val unmatched = rows.filter { (_, location, _) ->
            active.none { it.location == location } && folders.none { it.uri.toString() == location }
        }
        val identities = unmatched.associateWith { repo.chapterHashes(it.second) }
        val grouped = candidates.filter { repo.registeredID(it.location) == null }.groupBy { book ->
            book.chapters.associate { it.id to it.hash }
        }
        for ((hashes, books) in grouped) {
            if (hashes.isEmpty() || hashes.values.any { it == null }) { continue }
            val matches = identities.filterValues { it == hashes }.keys
            if (matches.size > 1 || (matches.isNotEmpty() && books.size > 1)) {
                error("Ambiguous moved manga. Keep one verified copy before refreshing.")
            }
            for (book in books) {
                val inTrash = book in external
                val match = matches.singleOrNull()
                if (match == null && !inTrash) { continue }
                if (match == null && (book.folderID == null || books.size != 1 ||
                    rows.any { it.first == book.folderID || repo.chapterHashes(it.second) == hashes })) { continue }
                if (match != null && match.third == inTrash) { continue }
                if (inTrash && match == null && db.rawQuery("SELECT 1 FROM Manga WHERE MangaID=?",
                    arrayOf(book.folderID.toString())).use { it.moveToFirst() }) { continue }
                val previous = match?.second ?: book.location
                val name = folders.singleOrNull { it.uri.toString() == book.location }?.name
                db.beginTransaction()
                try {
                    if (match?.third == true) {
                        db.execSQL("UPDATE Manga SET IsTrashed=0, OriginalLocation=NULL, OriginalParentUri=NULL, OriginalFolderName=NULL WHERE MangaID=?",
                            arrayOf(match.first))
                    }
                    val id = repo.getOrRegisterManga(book, match?.first, previous)
                    if (inTrash) {
                        db.execSQL("""UPDATE Manga SET IsTrashed=1, OriginalLocation=?, OriginalParentUri=?,
                            OriginalFolderName=? WHERE MangaID=?""", arrayOf(previous, library.toString(), checkNotNull(name), id))
                    }
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
        }
    }

    fun list(): List<BinItem> = buildList {
        val base = checkNotNull(androidx.documentfile.provider.DocumentFile.fromTreeUri(context, root))
        val bin = base.findFile("Trash")
        val folders = bin?.let { children(it.uri) }.orEmpty()
            .filter { it.folder }.associateBy { it.uri.toString() }
        db.rawQuery("SELECT MangaID,MangaName,MangaFileLocation,OriginalParentUri,OriginalFolderName FROM Manga WHERE IsTrashed=1", null).use { rows ->
            while (rows.moveToNext()) {
                val path = rows.getString(2)
                val uri = Uri.parse(path)
                if (uri.authority != root.authority || Docs.getTreeDocumentId(uri) != Docs.getTreeDocumentId(root)) { continue }
                val book = if (path in folders) { runCatching { ComicLibrary.reload(context, uri) }.getOrNull() } else { null }
                add(BinItem(rows.getLong(0), rows.getString(1), path, rows.getString(3), rows.getString(4),
                    book, if (book == null) { 0L } else { children(uri).sumOf { it.size } },
                    missing = bin != null && path !in folders))
            }
        }
        for ((key, value) in prefs.all) {
            if (!key.startsWith("$root/")) { continue }
            val record = JSONObject(value as String)
            val id = record.getLong("id")
            if (repo.registeredID(record.getString("path")) == null) {
                add(BinItem(id, record.getString("title"), record.getString("path"), "", "", null, 0, true))
            }
        }
    }

    fun purge(item: BinItem) {
        val key = "$root/${item.id}"
        val folder = Uri.parse(item.location)
        finishPurge(item.pending, prepare = {
            val bin = checkNotNull(androidx.documentfile.provider.DocumentFile.fromTreeUri(context, root)
                ?.findFile("Trash")) { "Bin unavailable." }
            val present = children(bin.uri).any { it.uri == folder && it.folder }
            check(present != item.missing) { "Bin changed. Review again." }
            val hashes = JSONObject()
            if (present) {
                val files = children(folder)
                val chapters = repo.getReadingPlan(item.id).chapters
                val known = repo.chapterHashes(item.location)
                check(chapters.isNotEmpty() && files.all { file ->
                    !file.folder && (file.name in setOf("cover.webp", "ComicInfo.xml") ||
                        chapters.any { it.fileLocation == file.uri.toString() })
                } && chapters.all { chapter ->
                    val file = files.single { it.uri.toString() == chapter.fileLocation }
                    val expected = known[chapter.chapterID]
                    expected != null && expected == ChapterHash.read(context, file, true)
                }) { "Cannot verify package ownership. Deletion blocked." }
                for (file in files) { hashes.put(file.name, journal.signature(file.uri)) }
            }
            val record = JSONObject().put("id", item.id).put("title", item.title)
                .put("path", item.location).put("files", hashes)
                .put("chapters", org.json.JSONArray(repo.getReadingPlan(item.id).chapters.map { it.fileLocation }))
            check(prefs.edit().putString(key, record.toString()).commit())
            commit {
                db.execSQL("INSERT OR IGNORE INTO RetiredManga VALUES (?)", arrayOf(item.id))
                check(db.delete("Manga", "MangaID=? AND IsTrashed=1 AND MangaFileLocation=?",
                    arrayOf(item.id.toString(), item.location)) == 1)
                for (table in listOf("MangaChapter", "MangaAltName", "MangaTag")) {
                    check(db.rawQuery("SELECT 1 FROM $table WHERE MangaID=?", arrayOf(item.id.toString()))
                        .use { !it.moveToFirst() })
                }
            }
        }, removeVerifiedPackage = {
            val saved = JSONObject(checkNotNull(prefs.getString(key, null)))
            check(saved.getString("path") == item.location && repo.registeredID(item.location) == null)
            val expected = saved.getJSONObject("files")
            if (expected.length() > 0 && children(trash).any { it.uri == folder && it.folder }) {
                val remaining = children(folder)
                check(remaining.all { !it.folder && expected.optString(it.name) == journal.signature(it.uri) })
                for (file in remaining) { check(Docs.deleteDocument(resolver, file.uri)) }
                check(children(folder).isEmpty() && Docs.deleteDocument(resolver, folder))
                check(children(trash).none { it.uri == folder })
            }
        }, clearState = {
            val saved = JSONObject(checkNotNull(prefs.getString(key, null)))
            val reader = context.getSharedPreferences("Reader", 0)
            val edit = reader.edit()
            reader.all.keys.filter { it.startsWith("manga.${item.id}.") }.forEach { edit.remove(it) }
            check(edit.commit())
            val dismissals = context.getSharedPreferences("update-dismissals", 0)
            val cleanup = dismissals.edit()
            dismissals.all.keys.filter { it.endsWith("/${item.id}") }.forEach { cleanup.remove(it) }
            check(cleanup.commit())
            val cache = context.getSharedPreferences("page-hash-v1", 0).edit()
            for (uri in saved.optJSONArray("chapters")?.let { array ->
                (0 until array.length()).map { array.getString(it) }
            }.orEmpty()) { cache.remove(uri) }
            check(cache.commit())
            check(prefs.edit().remove(key).commit())
        })
    }
}

internal fun finishPurge(
    pending: Boolean,
    prepare: () -> Unit,
    removeVerifiedPackage: () -> Unit,
    clearState: () -> Unit,
) {
    if (!pending) { prepare() }
    removeVerifiedPackage()
    clearState()
}

internal fun File.fileHash(): String {
    val hash = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val bytes = ByteArray(65536)
        while (true) {
            val n = input.read(bytes)
            if (n < 0) { break }
            hash.update(bytes, 0, n)
        }
    }
    return hash.digest().joinToString("") { "%02x".format(it) }
}
