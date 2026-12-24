package com.gabriel.komiunku.BackEnd.Versioning

import android.net.Uri
import android.provider.DocumentsContract
import com.gabriel.komiunku.BackEnd.*
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import java.time.OffsetDateTime

// ========== SNAPSHOTS ==========

internal fun VersionStore.snapshot(id: Long, book: LibraryBook, at: String): List<Delta> {
    fun field(name: String, values: List<String>?) = Delta(Field(id, name), null, values, at)
    val cover = book.cover?.let {
        val bytes = read(Uri.parse(it))
        val name = "$id-${digest(bytes)}.webp"
        val file = assets.findFile(name)
        if (file == null) {
            write(checkNotNull(assets.createFile("image/webp", name)).uri, bytes)
        } else {
            check(read(file.uri).contentEquals(bytes))
        }
        name
    }
    return listOf(
        field("OfficialName", listOf(book.name)), field("AlternativeNames", book.alternativeNames.sorted()),
        field("Tags", book.tags.sorted()), field("Summary", book.description?.let { listOf(it) }),
        field("Writer", listOf(book.info.author)), field("Penciller", listOf(book.info.artist)),
        field("Status", listOf(book.info.status.name)), field("Cover", cover?.let { listOf(it) }),
    )
}

internal fun VersionStore.asset(name: String): ByteArray {
    val bytes = read(checkNotNull(assets.findFile(name)) { "Missing cover $name" }.uri)
    check(name.endsWith("-${digest(bytes)}.webp")) { "Damaged cover $name" }
    return bytes
}

internal fun VersionStore.verifyAssets(changes: List<Delta>) {
    changes.filter { it.key.name == "Cover" }.flatMap { it.before.orEmpty() + it.after.orEmpty() }
        .distinct().forEach { asset(it) }
}

private fun VersionStore.live(id: Long): LibraryBook {
    val repository = MangaRepository(context)
    val uri = Uri.parse(checkNotNull(repository.location(id)) { "Missing manga $id" })
    require(android.provider.DocumentsContract.getTreeDocumentId(uri) ==
        android.provider.DocumentsContract.getTreeDocumentId(root) && uri.authority == root.authority)
    return ComicLibrary.reload(context, uri)
}

private fun VersionStore.journal(data: Version?) {
    val prefs = context.getSharedPreferences("versioning", 0)
    val value = data?.let { Report(library, "PENDING", it.day.toString(), it.created, listOf(it), first, zone.id).xml() }
    check(prefs.edit().putString("pending:$root", value).commit())
}

internal fun VersionStore.begin(id: Long, book: LibraryBook) {
    val at = now()
    journal(Version(history.size.toLong(), "EDIT", at, at, snapshot(id, book, at)))
}

internal fun VersionStore.finish(book: LibraryBook? = null) {
    val text = context.getSharedPreferences("versioning", 0).getString("pending:$root", null) ?: return
    val pending = parseReport(text)
    check(pending.library == library)
    val op = pending.history.single()
    if (history.lastOrNull()?.updated == op.updated) {
        journal(null)
        return
    }
    if (op.type == "EDIT") {
        val id = op.changes.first().key.id
        if (book == null) {
            val repo = MangaRepository(context)
            val location = repo.location(id)
            if (location !in repo.registeredFolders()) {
                val dir = MainFolderManager.getOrCreateCBZDirectory(context, root)
                PackageConversion(context, root).reconcile(ComicLibrary.scan(context, dir))
                if (repo.location(id) == location) {
                    journal(null)
                    return
                }
            }
        }
        val current = book ?: live(id)
        val after = snapshot(id, current, op.updated).associateBy { it.key }
        val edits = op.changes.map { old -> after.getValue(old.key).copy(before = old.after) }
            .filter { it.before != it.after }
        if (edits.isNotEmpty()) {
            val updated = OffsetDateTime.parse(op.updated).toInstant().toEpochMilli()
            MangaRepository(context).getOrRegisterManga(current.copy(lastUpdated = maxOf(updated, current.lastUpdated)), id)
        }
        record(edits, op.updated)
    } else {
        for ((id, edits) in op.changes.groupBy { it.key.id }) {
            apply(id, edits, op.updated)
        }
        record(op.changes, op.updated, op.target)
    }
    journal(null)
}

internal fun VersionStore.prepare() {
    finish()
    compile()
}

// ========== RESTORATION ==========

internal data class RestoreScope(val available: Set<Long>, val trashed: Set<Long>, val missing: Set<Long>)

internal fun VersionStore.restoreScope(changes: List<Delta>): RestoreScope {
    val repo = MangaRepository(context)
    val ids = changes.map { it.key.id }.toSet()
    val active = ids.filterTo(mutableSetOf()) { id ->
        repo.location(id) != null && runCatching { live(id) }.isSuccess
    }
    val trashed = (ids - active).filterTo(mutableSetOf()) { repo.trashed(it) }
    return RestoreScope(active, trashed, ids - active - trashed)
}

internal fun VersionStore.restore(target: Long, expected: List<Version>, confirmed: Set<Long>) {
    check(history == expected) { "History changed. Preview again." }
    val at = now()
    val changes = rollback(history, target, at)
    check(restoreScope(changes).available == confirmed) { "Availability changed. Preview again." }
    val edits = changes.filter { it.key.id in confirmed }
    require(history.size.toLong() > target)
    require(edits.isNotEmpty()) { "Already at the selected state." }
    verifyAssets(edits)
    val snapshots = edits.map { it.key.id }.distinct().flatMap { snapshot(it, live(it), at) }
    val fields = snapshots.associateBy { it.key }
    check(edits.all { fields.getValue(it.key).after == it.before }) { "Live metadata differs from history." }
    val day = OffsetDateTime.parse(at).toLocalDate()
    val backup = Version(history.size.toLong(), "SNAPSHOT", at, at, snapshots)
    val time = stamp(at).split(" ")
    publish(Report(library, "BACKUP", day.toString(), at, history.filter { it.day == day } + backup, first, zone.id),
        "${time.first()} restore backup ${time.last()}")
    journal(Version(history.size.toLong(), "RESTORE", at, at, edits, target))
    finish()
}

private fun VersionStore.apply(id: Long, edits: List<Delta>, at: String) {
    val book = live(id)
    val fields = snapshot(id, book, at).associate { it.key.name to it.after }.toMutableMap()
    for (edit in edits) {
        val current = fields.getValue(edit.key.name)
        check(current == edit.before || current == edit.after) { "External changes on $id" }
        fields[edit.key.name] = edit.after
    }
    fun scalar(key: String) = fields[key]?.singleOrNull().orEmpty()
    val names = edits.map { it.key.name }
    val folder = Uri.parse(book.location)
    if ("Cover" in names) {
        val bytes = fields["Cover"]?.single()?.let { asset(it) }
        if (bytes == null) {
            book.cover?.let { check(DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(it))) }
        } else {
            val target = book.cover?.let(Uri::parse) ?: checkNotNull(
                DocumentsContract.createDocument(context.contentResolver, folder, "image/webp", "cover.webp"))
            write(target, bytes)
        }
    }
    fun reimport() {
        val saved = ComicLibrary.reload(context, folder, recover = false)
        MangaRepository(context).getOrRegisterManga(saved.copy(lastUpdated =
            maxOf(saved.lastUpdated, OffsetDateTime.parse(at).toInstant().toEpochMilli())), id)
    }
    if (names.all { it == "Cover" }) {
        reimport()
        return
    }
    ComicInfoManager.updateMetadata(context, Uri.parse(book.comicInfoLocation), ::reimport) { original ->
        var bytes = original
        if ("OfficialName" in names || "AlternativeNames" in names) {
            bytes = ComicInfoManager.rewriteNames(bytes, scalar("OfficialName"), fields["AlternativeNames"].orEmpty())
        }
        if ("Tags" in names) {
            bytes = ComicInfoManager.rewriteTags(bytes, fields["Tags"].orEmpty().toSet())
        }
        if (names.any { it in setOf("Writer", "Penciller", "Status", "Summary") }) {
            val info = PublicationInfo(scalar("Writer"), scalar("Penciller"), PublicationStatus.fromXml(scalar("Status")))
            bytes = ComicInfoManager.rewriteInfo(bytes, info, scalar("Summary"))
        }
        bytes
    }
}
