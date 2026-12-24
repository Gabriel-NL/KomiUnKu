package com.gabriel.komiunku.BackEnd

import android.net.Uri
import android.provider.DocumentsContract
import com.gabriel.komiunku.BackEnd.Versioning.*
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.zip.*
import org.json.JSONObject
import org.w3c.dom.Element

// ========== IMPORT SELECTION ==========

internal enum class Group(val label: String) {
    INFO("Manga information"), ALIASES("Alternative names"), TAGS("Tags"), COVER("Cover"),
    NEW("New chapters"), MODIFIED("Modified chapters"), REMOVE("Remove missing chapters"),
    PROGRESS("Restore backed-up reading progress"),
}

internal data class PackageData(val dir: File, val meta: ComicManifest, val hashes: Map<String, String>) {
    val chapters = meta.chapters.associateBy { it.id }
    val size get() = hashes.keys.sumOf { File(dir, it).length() }
}

internal fun packageData(dir: File): PackageData {
    val files = checkNotNull(dir.listFiles()).filter { it.name != "ExportManifest.xml" }
    val xml = File(dir, "ComicInfo.xml")
    require(xml.length() in 1..MAX_XML) { "Missing or oversized ComicInfo.xml" }
    val names = files.filter { it.extension.equals("cbz", true) }.associate { it.name to it.name }
    val text = xml.readText()
    val parsed = checkNotNull(ComicLibrary.parse(text, names)) { "No readable chapter list." }
    val nodes = ComicInfoManager.parseRoot(text).getElementsByTagName("Chapter")
    require(parsed.chapters.size == nodes.length && names.size == nodes.length) {
        "Every chapter must match exactly one CBZ. Check filenames."
    }
    require(parsed.title.isNotBlank()) { "Manga title is required." }
    return PackageData(dir, parsed, files.associate { it.name to it.fileHash() })
}

internal data class ImportPlan(
    val root: Uri, val id: Long, val live: PackageData, val incoming: PackageData,
    val changes: Map<Group, String>, val conflicts: Set<String>, val baselineIDs: Set<Int>,
    val progress: String? = null,
) {
    val work get() = live.dir.parentFile!!
    fun selected(groups: Set<Group>): List<Pair<ChapterFile, PackageData>> {
        val result = mutableListOf<Pair<ChapterFile, PackageData>>()
        for (chapter in live.meta.chapters) {
            val replacement = incoming.chapters[chapter.id]
            if (replacement == null && chapter.id in baselineIDs && Group.REMOVE in groups) { continue }
            result.add(if (replacement != null && Group.MODIFIED in groups) {
                replacement to incoming
            } else { chapter to live })
        }
        if (Group.NEW in groups) {
            result.addAll(incoming.meta.chapters.filter { it.id !in live.chapters }.map { it to incoming })
        }
        return result
    }

    fun xml(groups: Set<Group>): ByteArray {
        val old = live.meta
        val new = incoming.meta
        var data = File(live.dir, "ComicInfo.xml").readBytes()
        if (Group.INFO in groups) { data = ComicInfoManager.rewriteInfo(data, new.info, new.description.orEmpty()) }
        if (Group.INFO in groups || Group.ALIASES in groups) {
            val title = if (Group.INFO in groups) { new.title } else { old.title }
            val names = if (Group.ALIASES in groups) { new.alternativeNames } else { old.alternativeNames }
            data = ComicInfoManager.rewriteNames(data, title, (names - title).toList())
        }
        if (Group.TAGS in groups) { data = ComicInfoManager.rewriteTags(data, new.tags) }
        val document = ComicInfoManager.parseRoot(data.decodeToString())
        val parent = document.getElementsByTagName("Chapters").item(0)
        while (parent.hasChildNodes()) { parent.removeChild(parent.firstChild) }
        val names = mutableSetOf<String>()
        val chapters = selected(groups)
        require(chapters.isNotEmpty()) { "Keep at least one chapter." }
        for ((chapter, _) in chapters) {
            require(names.add(fileKey(chapter.location))) { "Filename conflict: ${chapter.location}" }
            parent.appendChild(document.ownerDocument.createElement("Chapter").apply {
                setAttribute("ID", chapter.id.toString())
                setAttribute("Number", chapter.number)
                setAttribute("File", chapter.location)
            })
        }
        return ComicInfoManager.serialize(document)
    }

    fun files(groups: Set<Group>): List<File> {
        val cover = if (Group.COVER in groups) { incoming } else { live }
        return selected(groups).map { (chapter, source) -> File(source.dir, chapter.location) } +
            listOfNotNull(File(cover.dir, "cover.webp").takeIf { it.isFile })
    }
}

// ========== ROUND TRIP ==========

internal class MangaTransfer(private val ops: BinOperations, private val id: Long) {
    private val records = ops.context.getSharedPreferences("manga-exports", 0)
    private fun workspace() = File(ops.context.cacheDir, "transfer-${UUID.randomUUID()}").apply { check(mkdir()) }

    fun export(uri: Uri) {
        val work = workspace()
        try {
            val input = ops.inventory(id)
            val dir = File(work, "package")
            ops.snapshot(input, dir)
            val data = packageData(dir)
            val token = UUID.randomUUID().toString()
            val doc = ComicInfoManager.parseRoot("<ComicInfo/>").ownerDocument
            val node = doc.createElement("ExportManifest")
            node.setAttribute("ExportID", token)
            node.setAttribute("MangaID", id.toString())
            node.setAttribute("FormatVersion", "1")
            node.setAttribute("ExportedAt", Instant.now().toString())
            for ((name, hash) in data.hashes) {
                node.appendChild(doc.createElement("File").apply {
                    setAttribute("Name", name)
                    setAttribute("SHA256", hash)
                    data.meta.chapters.find { it.location == name }?.let { setAttribute("ChapterID", it.id.toString()) }
                })
            }
            val manifest = File(dir, "ExportManifest.xml")
            manifest.writeBytes(ComicInfoManager.serialize(node))
            val folder = input.name.replace(Regex("""[^\p{L}\p{N} ._\[\]-]"""), "_").take(150)
            val archive = File(work, "out.zip")
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                zip.setLevel(0)
                for (file in checkNotNull(dir.listFiles())) {
                    zip.putNextEntry(ZipEntry("$folder/${file.name}"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            val verified = File(work, "verify")
            unpack(archive, verified)
            check(packageData(verified).hashes == data.hashes)
            checkNotNull(ops.resolver.openOutputStream(uri, "wt")).use { out ->
                archive.inputStream().use { it.copyTo(out) }
            }
            check(ops.journal.signature(uri) == archive.fileHash()) { "Export verification failed." }
            check(records.edit().putString("${ops.root}/$id/$token", manifest.fileHash()).commit())
        } finally { work.deleteRecursively() }
    }

    // ========== VERIFIED INSTALLATION ==========

    private fun backup() {
        val root = MainFolderManager.getOrCreateDirectory(ops.context, ops.root, "Backups")
        val folder = listOf("Imports", id.toString(), Instant.now().toString().replace(':', '-')).fold(root) { dir, name ->
            dir.findFile(name) ?: checkNotNull(dir.createDirectory(name))
        }
        val versions = VersionStore(ops.context, ops.root)
        val plan = ops.repo.getReadingPlan(id)
        val progress = JSONObject().put("chapters", plan.chapters.map { "${it.chapterID}:${it.isRead}" })
        ops.db.rawQuery("SELECT DateLastOpened,LastOpenedChapter,LastOpenedPage FROM Manga WHERE MangaID=?",
            arrayOf(id.toString())).use { row ->
            check(row.moveToFirst())
            for (i in 0..2) { progress.put(row.getColumnName(i), row.getString(i)) }
        }
        versions.write(checkNotNull(folder.createFile("application/json", "progress.json")).uri,
            progress.toString().toByteArray())
        val uri = checkNotNull(folder.createFile("application/zip", "Restore.zip")).uri
        export(uri)
        check(records.edit().putString("backup:${ops.root}:$id", uri.toString())
            .putString("progress:$uri", progress.toString())
            .putString("signature:$uri", ops.journal.signature(uri)).commit())
    }

    fun latestBackup(): Uri = Uri.parse(checkNotNull(records.getString("backup:${ops.root}:$id", null)) {
        "No import backup available."
    })

    fun apply(plan: ImportPlan, groups: Set<Group>) {
        require(plan.root == ops.root && plan.id == id && groups.isNotEmpty() && plan.changes.keys.containsAll(groups))
        val versions = VersionStore(ops.context, ops.root)
        versions.prepare()
        val input = ops.inventory(id)
        val hashes = input.files.associate { it.uri to ops.journal.signature(it.uri) }
        val verified = File(plan.work, "recheck")
        ops.snapshot(input, verified)
        check(packageData(verified).hashes == plan.live.hashes) { "Phone files changed. Preview again." }
        val result = File(plan.work, "result")
        check(result.mkdir())
        File(result, "ComicInfo.xml").writeBytes(plan.xml(groups))
        for (file in plan.files(groups)) { file.copyTo(File(result, file.name)) }
        val final = packageData(result)
        val old = plan.live.meta
        val before = LibraryBook(old.title, input.folder.toString(), old.chapters,
            input.files.find { it.name.endsWith(".webp", true) }?.uri?.toString(),
            tags = old.tags, description = old.description, alternativeNames = old.alternativeNames, info = old.info)
        val at = versions.now()
        val initial = versions.snapshot(id, before, at)
        validatePages(result)
        backup()
        val journal = ops.journal
        try {
            val folder = if (input.loose) {
                journal.create(input.parent, input.name, DocumentsContract.Document.MIME_TYPE_DIR)
            } else { input.folder }
            ops.hold(input, hashes)
            val saved = ops.install(folder, result).copy(lastUpdated = System.currentTimeMillis())
            check(saved.chapters.map { it.id } == final.meta.chapters.map { it.id })
            val after = versions.snapshot(id, saved, at).associateBy { it.key }
            val event = Delta(Field(id, "Import:${journal.token}"), null, groups.map { it.label }, at)
            val changes = listOf(event) + initial.map { after.getValue(it.key).copy(before = it.after) }
                .filter { it.before != it.after }
            val version = Version(1, "DAILY", at, at, changes)
            val report = Report(versions.library, "DAILY", version.day.toString(), at, listOf(version),
                versions.first, versions.zone.id).xml()
            journal.ready(report, null)
            ops.commit {
                ops.repo.getOrRegisterManga(saved, id, input.folder.toString())
                ops.db.execSQL("""UPDATE Manga SET LastOpenedChapter=NULL,LastOpenedPage=NULL,DateLastOpened=NULL
                    WHERE MangaID=? AND LastOpenedChapter NOT IN
                    (SELECT ChapterID FROM MangaChapter WHERE MangaID=? AND ReadingOrder>0)""", arrayOf(id, id))
                for (removed in plan.live.chapters.keys - final.chapters.keys) {
                    ops.db.delete("MangaChapter", "MangaID=? AND ChapterID=?", arrayOf(id.toString(), removed.toString()))
                }
                for (chapter in saved.chapters) {
                    val previous = plan.live.chapters[chapter.id] ?: continue
                    if (plan.live.hashes[previous.location] == final.hashes[final.chapters.getValue(chapter.id).location]) { continue }
                    val count = ZipFile(File(result, final.chapters.getValue(chapter.id).location)).use { CBZReader.pages(it).size }
                    ops.db.execSQL("UPDATE Manga SET LastOpenedPage=min(LastOpenedPage,?) WHERE MangaID=? AND LastOpenedChapter=?",
                        arrayOf(count, id, chapter.id))
                }
                if (Group.PROGRESS in groups) {
                    val progress = JSONObject(checkNotNull(plan.progress))
                    val flags = progress.getJSONArray("chapters")
                    for (i in 0 until flags.length()) {
                        val (number, read) = flags.getString(i).split(":")
                        ops.db.execSQL("UPDATE MangaChapter SET IsRead=? WHERE MangaID=? AND ChapterID=?",
                            arrayOf(if (read.toBoolean()) { 1 } else { 0 }, id, number.toInt()))
                    }
                    val last = progress.optInt("LastOpenedChapter")
                    if (last in final.chapters || last == 0) {
                        val values = android.content.ContentValues()
                        for (field in listOf("LastOpenedPage","DateLastOpened","LastOpenedChapter")) {
                            if (progress.has(field)) { values.put(field, progress.getLong(field)) }
                            else { values.putNull(field) }
                        }
                        ops.db.update("Manga", values, "MangaID=?", arrayOf(id.toString()))
                    }
                }
            }
        } finally { journal.recover() }
    }

    fun preview(uri: Uri): ImportPlan {
        val work = workspace()
        try {
            val archive = File(work, "in.zip")
            checkNotNull(ops.resolver.openInputStream(uri)).use { source ->
                archive.outputStream().use { source.boundedCopy(it, MAX_PACKAGE) }
            }
            val dir = File(work, "incoming")
            val progress = records.getString("progress:$uri", null)?.takeIf {
                archive.fileHash() == records.getString("signature:$uri", null)
            }
            unpack(archive, dir)
            archive.delete()
            val manifest = File(dir, "ExportManifest.xml")
            require(manifest.isFile) { "Missing ExportManifest.xml. Use a ZIP exported by this installation." }
            val node = xmlRoot(manifest.readText())
            val token = node.getAttribute("ExportID")
            require(node.tagName == "ExportManifest" && node.getAttribute("FormatVersion") == "1" &&
                node.getAttribute("MangaID") == id.toString() &&
                records.getString("${ops.root}/$id/$token", null) == manifest.fileHash()) {
                "Unknown export, modified manifest or wrong manga."
            }
            val baseline = node.children("File").associate { it.getAttribute("Name") to it.getAttribute("SHA256") }
            val ids = node.children("File").mapNotNull { it.getAttribute("ChapterID").toIntOrNull() }.toSet()
            val incoming = packageData(dir)
            validatePages(dir)
            val original = File(work, "live")
            ops.snapshot(ops.inventory(id), original)
            val live = packageData(original)
            val conflicts = (baseline.keys + live.hashes.keys).filter { baseline[it] != live.hashes[it] }.toSet()
            val old = live.meta
            val new = incoming.meta
            val changes = linkedMapOf<Group, String>()
            fun diff(group: Group, a: Any?, b: Any?) {
                if (a != b) { changes[group] = "$a → $b" }
            }
            diff(Group.INFO, listOf(old.title, old.description, old.info), listOf(new.title, new.description, new.info))
            diff(Group.ALIASES, old.alternativeNames, new.alternativeNames)
            diff(Group.TAGS, old.tags, new.tags)
            if ("cover.webp" in incoming.hashes && incoming.hashes["cover.webp"] != live.hashes["cover.webp"]) {
                changes[Group.COVER] = "Replace cover"
            }
            for (chapter in new.chapters) {
                val previous = live.chapters[chapter.id]
                val group = when {
                    previous == null -> Group.NEW
                    previous != chapter || live.hashes[previous.location] != incoming.hashes[chapter.location] -> Group.MODIFIED
                    else -> continue
                }
                changes[group] = changes[group].orEmpty() + "${previous?.number?.let { "$it → " }.orEmpty()}${chapter.number}  "
            }
            val missing = old.chapters.filter { it.id !in incoming.chapters && it.id in ids }
            if (missing.isNotEmpty()) { changes[Group.REMOVE] = missing.joinToString { it.number } }
            if (progress != null) { changes[Group.PROGRESS] = "Replace current progress for matching chapters" }
            return ImportPlan(ops.root, id, live, incoming, changes, conflicts, ids, progress)
        } catch (error: Exception) {
            work.deleteRecursively()
            throw error
        }
    }
}
