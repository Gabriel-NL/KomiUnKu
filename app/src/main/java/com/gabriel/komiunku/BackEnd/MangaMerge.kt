package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.Versioning.*
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.ViewModels.MangaCatalogueEntry

// ========== VERIFIED INPUTS ==========

internal data class MergeInput(
    val id: Long,
    val book: LibraryBook,
    val folder: Uri,
    val files: List<ComicLibrary.Child>,
    val signatures: Map<Uri, String>,
)

internal data class MergePreview(val destination: MergeInput, val source: MergeInput, val chapter: Int)

internal class MangaMerge(private val context: Context, private val root: Uri) {
    private val repository = MangaRepository(context)
    private val journal = MergeJournal(context, root)

    private fun inspect(entry: MangaCatalogueEntry, source: Boolean): MergeInput {
        val id = entry.mangaID
        val folder = Uri.parse(entry.mangaFolder ?: checkNotNull(entry.parent))
        check(DocumentsContract.getTreeDocumentId(folder) == DocumentsContract.getTreeDocumentId(root) &&
            folder.authority == root.authority) { "Library changed. Refresh first." }
        val files = ComicLibrary.children(context, folder)
        val loose = entry.mangaFolder == null
        val original = if (loose) {
            LibraryBook(
                entry.mangaName, entry.fileLocation, listOf(ChapterFile(1, "1", entry.fileLocation)),
                MangaCover.standaloneCovers(context, root)["$id.webp"],
                tags = repository.getTagsByManga()[id].orEmpty(),
                alternativeNames = repository.getAlternativeNames(id).toSet(),
            )
        } else {
            ComicLibrary.reload(context, folder)
        }
        check(repository.registeredID(original.location) == id && original.name == entry.mangaName &&
            original.chapters.size == entry.chapterCount) { "Library changed. Refresh first." }
        val chapters = original.chapters.map { chapter ->
            val file = files.single { it.uri.toString() == chapter.location }
            checkNotNull(CBZReader.getCover(context, file.uri)) { "Cannot decode chapter ${chapter.number}." }
            chapter.copy(hash = ChapterHash.read(context, file, force = true, verifyImages = true))
        }
        val owned = chapters.map { it.location } + listOfNotNull(original.comicInfoLocation, original.cover)
        val members = files.filter { it.uri.toString() in owned }
        if (!loose) {
            val xml = checkNotNull(context.contentResolver.openInputStream(Uri.parse(original.comicInfoLocation)))
                .bufferedReader().use { it.readText() }
            val nodes = ComicInfoManager.parseRoot(xml).getElementsByTagName("Chapter")
            check(nodes.length == chapters.size && chapters.indices.all { i ->
                val name = nodes.item(i).attributes.getNamedItem("File").nodeValue
                members.any { it.name == name && it.uri.toString() == chapters[i].location }
            }) { "Repair missing chapter files before merging." }
            check(!source || members.size == files.size) { "Source folder contains unrelated files." }
        }
        val hashes = owned.associate { Uri.parse(it) to journal.signature(Uri.parse(it)) }
        return MergeInput(id, original.copy(chapters = chapters), folder, members, hashes)
    }

    fun preview(destination: MangaCatalogueEntry, source: MangaCatalogueEntry): MergePreview {
        check(AppSettings.getMainFolder(context) == root && destination.mangaID != source.mangaID)
        require(source.chapterCount == 1) { "Select a single-chapter manga." }
        journal.recover()
        val target = inspect(destination, false)
        val incoming = inspect(source, true)
        require(target.signatures.keys.intersect(incoming.signatures.keys).isEmpty())
        checkUniqueContent(target.book.chapters, incoming.book.chapters.single().hash)
        return MergePreview(target, incoming, repository.nextChapterID(target.id))
    }

    // ========== PACKAGE WRITES ==========

    private fun holdLoose(input: MergeInput) {
        val archive = input.files.single()
        journal.hold(input.folder, archive, input.signatures.getValue(archive.uri))
        input.book.cover?.let { cover ->
            val folder = MainFolderManager.getOrCreateDirectory(context, root, "Covers").uri
            val file = ComicLibrary.children(context, folder).single { it.uri.toString() == cover }
            journal.hold(folder, file, input.signatures.getValue(file.uri))
        }
    }

    private fun packageLoose(input: MergeInput): Pair<Uri, ByteArray> {
        val book = input.book
        val safe = book.name.map { if (it.isLetterOrDigit() || it in " .-_") { it } else { '_' } }
            .joinToString("").take(48).trim(' ', '.').ifEmpty { "Manga" }
        val folder = journal.create(input.folder, "$safe [${input.id}]", DocumentsContract.Document.MIME_TYPE_DIR)
        journal.copy(Uri.parse(book.location), journal.create(folder, "Chapter 1.cbz", "application/octet-stream"))
        book.cover?.let { journal.copy(Uri.parse(it), journal.create(folder, "cover.webp", "image/webp")) }
        val xml = """<ComicInfo><Chapters><Chapter ID="1" Number="1" File="Chapter 1.cbz"/></Chapters></ComicInfo>"""
        val names = ComicInfoManager.rewriteNames(xml.toByteArray(), book.name, book.alternativeNames.toList())
        return folder to ComicInfoManager.rewriteTags(names, book.tags)
    }

    private fun install(plan: MergePreview, options: MergeOptions, versions: VersionStore): LibraryBook {
        val target = plan.destination
        val book = target.book
        val (folder, original) = if (book.comicInfoLocation == null) {
            packageLoose(target)
        } else {
            target.folder to versions.read(Uri.parse(book.comicInfoLocation))
        }
        val xml = mergeXml(original, book, plan.source.book, options, plan.chapter)
        if (book.cover == null && insertionIndex(book.chapters.map { it.number }, options.number) == 0) {
            val cover = checkNotNull(CBZReader.getCover(context, Uri.parse(book.chapters.first().location)))
            val bytes = java.io.ByteArrayOutputStream().use { output ->
                check(cover.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 90, output))
                output.toByteArray()
            }
            versions.write(journal.create(folder, "cover.webp", "image/webp"), bytes)
        }
        val incoming = plan.source.book.chapters.single()
        val archive = journal.create(folder, "Chapter ${options.number}.cbz", "application/octet-stream")
        journal.copy(Uri.parse(incoming.location), archive)
        if (book.comicInfoLocation != null) {
            val file = target.files.single { it.uri.toString() == book.comicInfoLocation }
            journal.hold(folder, file, target.signatures.getValue(file.uri))
        }
        versions.write(journal.create(folder, "ComicInfo.xml", "text/xml"), xml)
        val result = ComicLibrary.reload(context, folder, recover = false)
        val hashes = book.chapters.associate { it.id to it.hash } + (plan.chapter to incoming.hash)
        check(result.chapters.associate { it.id to it.hash } == hashes) { "Chapter verification failed." }
        return result.copy(lastUpdated = System.currentTimeMillis())
    }

    // ========== TRANSACTION ==========

    fun execute(
        destination: MangaCatalogueEntry, source: MangaCatalogueEntry, plan: MergePreview, options: MergeOptions,
    ) {
        journal.recover()
        val target = plan.destination
        val incoming = plan.source
        val copySizes = incoming.files + if (target.book.comicInfoLocation == null) {
            target.files
        } else { emptyList() }
        val bytes = copySizes.sumOf { it.size } + 1024L * 1024
        val volume = DocumentsContract.getTreeDocumentId(root).substringBefore(':')
        if (root.authority == "com.android.externalstorage.documents" && volume == "primary") {
            val free = context.getExternalFilesDir(null)?.usableSpace
            check(free == null || free >= bytes) { "Insufficient storage to merge these chapters." }
        }
        val versions = VersionStore(context, root)
        versions.prepare()
        check(preview(destination, source) == plan) { "Files changed. Select the source again." }
        val library = MainFolderManager.getOrCreateCBZDirectory(context, root).uri
        try {
            val saved = install(plan, options, versions)
            val report = versions.mergeReport(
                journal.token, target.id, target.book, saved, incoming.id, incoming.book, plan.chapter,
            )
            if (target.book.comicInfoLocation == null) { holdLoose(target) }
            if (incoming.book.comicInfoLocation == null) {
                holdLoose(incoming)
            } else {
                for (file in incoming.files) {
                    journal.hold(incoming.folder, file, incoming.signatures.getValue(file.uri))
                }
            }
            val emptyFolder = incoming.book.location.takeIf {
                incoming.book.comicInfoLocation != null && incoming.folder != library
            }
            journal.ready(report, emptyFolder)
            check(AppSettings.getMainFolder(context) == root)
            repository.merge(
                journal.token, target.id, target.book.location, saved,
                incoming.id, incoming.book, plan.chapter, options.history,
            )
        } catch (failure: Exception) {
            journal.recover()
            throw failure
        }
        try {
            journal.recover()
        } catch (failure: Exception) {
            throw IllegalStateException("Merge saved. Refresh the library to finish recovery: ${failure.message}", failure)
        }
    }
}
