package com.gabriel.komiunku.BackEnd.Versioning

import com.gabriel.komiunku.BackEnd.LibraryBook

// ========== PERMANENT EVENTS ==========

internal fun VersionStore.mergeReport(
    token: String, destination: Long, before: LibraryBook, after: LibraryBook,
    source: Long, incoming: LibraryBook, chapter: Int,
): String {
    val at = now()
    val number = after.chapters.single { it.id == chapter }.number
    val changes = listOf(
        Delta(Field(destination, "Merge:$source:$token"), null, listOf(
            "${incoming.name} [$source] → ${after.name} [$destination]",
            "Chapter $number (ID $chapter)",
        ), at),
        Delta(Field(destination, "Tags"), before.tags.sorted(), after.tags.sorted(), at),
        Delta(Field(destination, "AlternativeNames"),
            before.alternativeNames.sorted(), after.alternativeNames.sorted(), at),
    ).filter { it.before != it.after }
    val version = Version(1, "DAILY", at, at, changes)
    return Report(library, "DAILY", version.day.toString(), at, listOf(version), first, zone.id).xml()
}

internal fun VersionStore.publishMerge(text: String) {
    val report = parseReport(text)
    check(report.library == library)
    val event = report.history.single()
    val key = event.changes.first().key
    if (history.none { version -> version.changes.any { it.key == key } }) {
        record(event.changes, event.created)
    }
}
