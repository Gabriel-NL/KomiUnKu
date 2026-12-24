package com.gabriel.komiunku.ui.ViewModels

import com.gabriel.komiunku.BackEnd.Database.MangaRepository.ShelfDates
import java.time.LocalDate
import kotlin.random.Random

// ========== SELECTION ==========

internal fun dailySuggestions(
    entries: List<MangaCatalogueEntry>,
    day: LocalDate,
    limit: Int,
): List<MangaCatalogueEntry> {
    require(limit >= 4 && limit % 4 == 0)
    return entries.distinctBy { it.mangaID }
        .sortedBy { it.mangaID }
        .shuffled(Random(day.toEpochDay()))
        .take(limit)
}

internal fun oldestFirst(
    entries: List<MangaCatalogueEntry>,
    dates: Map<Long, ShelfDates>,
    reading: Boolean,
    limit: Int,
): List<MangaCatalogueEntry> {
    fun timestamp(entry: MangaCatalogueEntry): Long? {
        val row = dates.getValue(entry.mangaID)
        return if (reading) { row.opened } else { row.updated }
    }
    return entries.filter { entry ->
        val row = dates[entry.mangaID]
        row != null && (!reading || !row.anonymous)
    }.sortedWith(
        compareBy<MangaCatalogueEntry> { timestamp(it) }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.mangaName }
            .thenBy { it.mangaID },
    ).take(limit)
}
