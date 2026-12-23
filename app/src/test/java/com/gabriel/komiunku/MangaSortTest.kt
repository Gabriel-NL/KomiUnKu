package com.gabriel.komiunku

import com.gabriel.komiunku.ui.Screens.MangaSort
import com.gabriel.komiunku.ui.Screens.TagMode
import com.gabriel.komiunku.ui.Screens.matchesTags
import com.gabriel.komiunku.ui.Screens.sortedCatalogue
import com.gabriel.komiunku.ui.ViewModels.MangaCatalogueEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaSortTest {
    private val books = listOf(
        MangaCatalogueEntry(1, "Beta", "b", chapterCount = 4, lastUpdated = 100),
        MangaCatalogueEntry(2, "alpha", "a", chapterCount = 4),
        MangaCatalogueEntry(3, "Delta", "d", chapterCount = 1, lastUpdated = 200),
        MangaCatalogueEntry(4, "Gamma", "g", chapterCount = 5, lastUpdated = 50),
    )

    @Test
    fun sortsByEachModeWithAlphabeticalTiesAndUnreadLast() {
        fun ids(mode: MangaSort) = books.sortedCatalogue(mode, mapOf(4L to 0, 1L to 1))
            .map { it.mangaID }
        assertEquals(listOf(2L, 1L, 3L, 4L), ids(MangaSort.NAME))
        assertEquals(listOf(4L, 2L, 1L, 3L), ids(MangaSort.CHAPTERS))
        assertEquals(listOf(3L, 1L, 4L, 2L), ids(MangaSort.UPDATES))
        assertEquals(listOf(4L, 1L, 2L, 3L), ids(MangaSort.RECENT))
    }

    @Test
    fun filtersAndSortsAcrossPageBoundaries() {
        val selection = mapOf("skip" to TagMode.EXCLUDE)
        val entries = (1..35).map { MangaCatalogueEntry(it.toLong(), "Book", "file", chapterCount = it) }
        val filtered = entries.filter {
            selection.matchesTags(if (it.mangaID == 35L) setOf("skip") else emptySet())
        }.sortedCatalogue(MangaSort.CHAPTERS, emptyMap())
        assertEquals(34L, filtered.first().mangaID)
        assertEquals(4L, filtered.drop(30).first().mangaID)
    }
}
