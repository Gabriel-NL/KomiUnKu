package com.gabriel.komiunku.BackEnd.Updates

import com.gabriel.komiunku.BackEnd.Versioning.Delta
import com.gabriel.komiunku.BackEnd.Versioning.Version
import java.time.OffsetDateTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ========== MODELS ==========

internal enum class Origin { LOCAL, ONLINE }

internal data class Revision(
    val id: Long,
    val kind: String,
    val changes: List<Delta>,
)

internal data class UpdateRow(
    val library: String,
    val mangaID: Long,
    val origin: Origin,
    val title: String,
    val changedAt: Instant,
    val summary: String,
    val revisions: List<Revision> = emptyList(),
    val unread: Set<String> = emptySet(),
) {
    val key get() = "$library/${origin.name}/$mangaID"
}

internal fun displayTime(time: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss")
        .withZone(zone).format(time)

// ========== GROUPING ==========

internal fun label(name: String) = when (name) {
    "Writer" -> "Author"
    "Penciller" -> "Artist"
    "Summary" -> "Description"
    "OfficialName" -> "Official name"
    "AlternativeNames" -> "Alternative names"
    else -> if (name.startsWith("Merge:")) { "Chapter added" } else if (name.startsWith("Import:")) { "Imported data" } else { name }
}

internal fun localRows(
    library: String,
    versions: List<Version>,
    titles: Map<Long, String>,
    dismissed: Set<String>,
): List<UpdateRow> {
    val groups = mutableMapOf<Long, MutableList<Revision>>()
    for (version in versions) {
        if (version.type !in setOf("DAILY", "RESTORE")) { continue }
        val visible = version.changes.filter { delta ->
            changeToken(library, version.id, delta) !in dismissed
        }
        for ((id, changes) in visible.groupBy { it.key.id }) {
            groups.getOrPut(id) { mutableListOf() }
                .add(Revision(version.id, version.type, changes))
        }
    }
    return groups.map { (id, revisions) ->
        val changes = revisions.flatMap { it.changes }
        UpdateRow(
            library, id, Origin.LOCAL, titles[id] ?: "Manga #$id",
            changes.maxOf { OffsetDateTime.parse(it.at).toInstant() },
            changes.map { label(it.key.name) }.distinct().joinToString(", "),
            revisions.sortedByDescending { it.id },
        )
    }
}

internal fun changeToken(library: String, version: Long, delta: Delta): String =
    "$library/LOCAL/${delta.key.id}/$version/${delta.key.name}/${delta.at}"

internal data class Release(
    val mangaID: Long,
    val sourceID: String,
    val chapterID: String,
    val detectedAt: java.time.Instant,
    val read: Boolean,
) {
    val token get() = "${sourceID.length}:$sourceID$chapterID"
}

internal fun onlineRows(
    library: String,
    releases: List<Release>,
    titles: Map<Long, String>,
    dismissed: (String) -> Set<String>,
): List<UpdateRow> = releases.groupBy { it.mangaID }.mapNotNull { (id, items) ->
    val hidden = dismissed("$library/ONLINE/$id")
    val pending = items.sortedByDescending { it.detectedAt }.distinctBy { it.token }
        .filter { !it.read && it.token !in hidden }
    if (pending.isEmpty()) { return@mapNotNull null }
    val count = pending.size
    UpdateRow(
        library, id, Origin.ONLINE, titles[id] ?: "Manga #$id",
        pending.maxOf { it.detectedAt },
        if (count == 1) { "1 chapter unread" } else { "$count chapters unread" },
        unread = pending.map { it.token }.toSet(),
    )
}

internal fun UpdateRow.tokens() = if (origin == Origin.ONLINE) {
    unread
} else {
    revisions.flatMap { revision ->
        revision.changes.map { changeToken(library, revision.id, it) }
    }.toSet()
}

internal fun visibleRows(rows: List<UpdateRow>, showLocal: Boolean, showOnline: Boolean) =
    rows.filter {
        when (it.origin) {
            Origin.LOCAL -> showLocal
            Origin.ONLINE -> showOnline
        }
    }.sortedWith(
        compareByDescending<UpdateRow> { it.changedAt }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            .thenBy { it.key },
    )
