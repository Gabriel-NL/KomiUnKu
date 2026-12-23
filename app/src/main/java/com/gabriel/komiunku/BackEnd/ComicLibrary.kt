package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import android.provider.DocumentsContract as Docs
import androidx.documentfile.provider.DocumentFile
import org.w3c.dom.Element

data class ChapterFile(val id: Int, val number: String, val location: String, val hash: String? = null)

data class ComicManifest(
    val title: String,
    val chapters: List<ChapterFile>,
    val tags: Set<String>,
    val description: String?,
    val alternativeNames: Set<String>,
    val info: PublicationInfo = PublicationInfo(),
)

data class LibraryBook(
    val name: String,
    val location: String,
    val chapters: List<ChapterFile>,
    val cover: String? = null,
    val folderID: Long? = null,
    val tags: Set<String> = emptySet(),
    val lastUpdated: Long = 0L,
    val description: String? = null,
    val alternativeNames: Set<String> = emptySet(),
    val comicInfoLocation: String? = null,
    val info: PublicationInfo = PublicationInfo(),
    val parent: String? = null,
)

internal fun normalizeTags(tags: Collection<String>): Set<String> =
    tags.asSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

object ComicLibrary {
    // ========== STORAGE ==========

    data class Child(val uri: Uri, val name: String, val folder: Boolean, val modified: Long, val size: Long)

    internal fun children(context: Context, folder: Uri): List<Child> {
        val query = Docs.buildChildDocumentsUriUsingTree(folder, Docs.getDocumentId(folder))
        val columns = arrayOf("document_id", "_display_name", "mime_type", "last_modified", "_size")
        val result = mutableListOf<Child>()
        checkNotNull(context.contentResolver.query(query, columns, null, null, null)).use { rows ->
            check(!rows.extras.getBoolean(Docs.EXTRA_LOADING)) { "Folder is still loading. Retry." }
            check(rows.extras.getString(Docs.EXTRA_ERROR) == null) { "Unable to list folder." }
            while (rows.moveToNext()) {
                result.add(Child(
                    Docs.buildDocumentUriUsingTree(folder, rows.getString(0)), rows.getString(1),
                    rows.getString(2) == Docs.Document.MIME_TYPE_DIR, rows.getLong(3), rows.getLong(4),
                ))
            }
        }
        return result
    }

    fun scan(
        context: Context,
        directory: DocumentFile,
        onFolderFailure: (Uri, String) -> Unit = { _, reason -> error(reason) },
    ): List<LibraryBook> {
        val books = mutableListOf<LibraryBook>()
        val known = MangaRepository(context).registeredFolders()
        val seen = mutableSetOf<Uri>()
        fun visit(folder: Uri, title: String) {
            if (!seen.add(folder)) { return }
            val files = children(context, folder)
            try {
                val found = readFolder(context, folder, title, files)
                check(folder.toString() !in known || found.any { it.comicInfoLocation != null }) {
                    "Missing ComicInfo.xml. Restore it and retry."
                }
                books.addAll(found)
            } catch (cancelled: java.util.concurrent.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onFolderFailure(folder, "$title: ${failure.message ?: "Cannot read manga folder"}")
            }
            files.filter { it.folder && !it.name.startsWith(".komi-stage-") }.forEach {
                visit(it.uri, it.name)
            }
        }
        visit(directory.uri, directory.name.orEmpty())
        return books
    }

    fun reload(context: Context, folder: Uri, recover: Boolean = true): LibraryBook {
        val name = DocumentFile.fromSingleUri(context, folder)?.name.orEmpty()
        return readFolder(context, folder, name, children(context, folder), true, recover)
            .firstOrNull { it.comicInfoLocation != null } ?: error("Missing or invalid ComicInfo.xml")
    }

    private fun readFolder(
        context: Context, folder: Uri, title: String, files: List<Child>, strict: Boolean = false,
        recover: Boolean = true,
    ): List<LibraryBook> {
        val books = mutableListOf<LibraryBook>()
        val archives = files.filter { !it.folder && it.name.endsWith(".cbz", true) }
        val locations = archives.associate { it.name to it.uri.toString() }
        require(locations.size == archives.size) { "Ambiguous archive names in $title" }
        val byUri = archives.associateBy { it.uri.toString() }
        val manifests = files.filter { it.name.equals("ComicInfo.xml", true) }
        require(manifests.size <= 1) { "Ambiguous ComicInfo.xml in $title" }
        val xml = manifests.singleOrNull()
        val claimed = mutableSetOf<String>()
        if (xml != null) {
            if (recover) { ComicInfoManager.recover(context, xml.uri) }
            val text = checkNotNull(context.contentResolver.openInputStream(xml.uri)).use {
                it.readBytes().decodeToString(throwOnInvalidSequence = true)
            }
            val expected = parseRootFiles(text)
            val missing = expected.filterValues { it !in locations }
            val resolved = locations.toMutableMap()
            if (missing.isNotEmpty()) {
                val hashes = MangaRepository(context).chapterHashes(folder.toString())
                val candidates = archives.filter { it.name !in expected.values }
                    .associateWith { ChapterHash.read(context, it, true) }
                for ((id, name) in missing) {
                    val hash = hashes[id]
                    val match = candidates.filterValues { hash != null && it == hash }.keys.singleOrNull()
                    check(match != null && missing.keys.count { hashes[it] == hash } == 1) {
                        "Missing or ambiguous chapter $name in $title. Check ComicInfo.xml."
                    }
                    resolved[name] = match.uri.toString()
                }
            }
            val manifest = parse(text, resolved)
            if (manifest != null) {
                val id = title.substringAfterLast('[', "").removeSuffix("]").toLongOrNull()
                val cover = files.firstOrNull { it.name.equals("cover.webp", true) }
                val chapters = manifest.chapters.map {
                    it.copy(hash = ChapterHash.read(context, byUri.getValue(it.location), false))
                }
                books.add(LibraryBook(
                    manifest.title.ifBlank { title.substringBeforeLast(" [") }, folder.toString(),
                    chapters, cover?.uri?.toString(), id?.takeIf { title.endsWith("]") && it > 0 },
                    manifest.tags, chapters.maxOf { byUri.getValue(it.location).modified },
                    manifest.description, manifest.alternativeNames, xml.uri.toString(), manifest.info,
                ))
                claimed.addAll(chapters.map { it.location })
            } else if (text.contains("<Chapters")) {
                error("No available chapters in $title")
            }
        }
        if (!strict) {
            for (file in archives) {
                val uri = file.uri.toString()
                if (uri !in claimed) {
                    books.add(LibraryBook(
                        file.name.dropLast(4), uri,
                        listOf(ChapterFile(1, "1", uri, ChapterHash.read(context, file, false))),
                        lastUpdated = file.modified, parent = folder.toString(),
                    ))
                }
            }
        }
        return books
    }

    private fun parseRootFiles(text: String): Map<Int, String> {
        val nodes = ComicInfoManager.parseRoot(text).getElementsByTagName("Chapter")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .filter { it.parentNode.nodeName == "Chapters" }
            .associate { it.getAttribute("ID").toInt() to it.getAttribute("File") }
    }

    // Only direct sibling archives can be referenced. XML order defines reading order.
    fun parse(text: String, archives: Map<String, String>): ComicManifest? {
        val root = ComicInfoManager.parseRoot(text)
        val sections = root.getElementsByTagName("Chapters")
        if (sections.length == 0) {
            return null
        }
        require(sections.length == 1 && sections.item(0).parentNode == root)
        val nodes = (sections.item(0) as Element).getElementsByTagName("Chapter")
        val ids = mutableSetOf<Int>()
        val used = mutableSetOf<String>()
        val chapters = mutableListOf<ChapterFile>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as Element
            require(node.parentNode == sections.item(0))
            val id = node.getAttribute("ID").toInt()
            val number = node.getAttribute("Number").trim()
            val file = node.getAttribute("File")
            require(file.endsWith(".cbz", true) && '/' !in file && '\\' !in file)
            require(id > 0 && ids.add(id) && number.isNotEmpty() && used.add(file))
            val location = archives[file] ?: continue
            chapters.add(ChapterFile(id, number, location))
        }
        if (chapters.isEmpty()) {
            return null
        }
        val name = listOf("OfficialName", "Series", "Title").firstNotNullOfOrNull { field ->
            val nodes = root.getElementsByTagName(field)
            (0 until nodes.length).asSequence().map { nodes.item(it) }
                .firstOrNull { it.parentNode == root }
                ?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        val tags = readTags(root)
        val summaries = root.getElementsByTagName("Summary")
        val description = (0 until summaries.length)
            .map { summaries.item(it) }
            .firstOrNull { it.parentNode == root }
            ?.textContent
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val alternativeNames = mutableSetOf<String>()
        val containers = root.getElementsByTagName("AlternativeNames")
        for (i in 0 until containers.length) {
            val container = containers.item(i)
            if (container.parentNode != root) {
                continue
            }
            val children = container.childNodes
            for (j in 0 until children.length) {
                val child = children.item(j)
                if (child is Element && child.tagName == "Name") {
                    val alias = child.textContent.orEmpty().trim()
                    if (alias.isNotEmpty()) {
                        alternativeNames.add(alias)
                    }
                }
            }
        }
        fun field(key: String): String {
            val children = root.childNodes
            return (0 until children.length).map { children.item(it) }
                .firstOrNull { it.nodeName == key }?.textContent.orEmpty().trim()
        }
        val info = PublicationInfo(field("Writer"), field("Penciller"),
            PublicationStatus.fromXml(field("KomiUnKuStatus")))
        return ComicManifest(name, chapters, tags, description, alternativeNames, info)
    }

    private fun readTags(root: Element): Set<String> {
        val children = root.childNodes
        val imported = mutableListOf<String>()
        for (i in 0 until children.length) {
            val field = children.item(i) as? Element ?: continue
            when (field.tagName) {
                "KomiUnKuTags" -> {
                    val nodes = field.childNodes
                    val custom = (0 until nodes.length).mapNotNull { index ->
                        val tag = nodes.item(index) as? Element
                        tag?.takeIf { it.tagName == "Tag" }?.textContent
                    }
                    return normalizeTags(custom)
                }
                "Genre", "Tags" -> imported.addAll(field.textContent.orEmpty().split(',', ';'))
            }
        }
        return normalizeTags(imported)
    }
}
