package com.gabriel.komiunku.ui.ViewModels

import com.gabriel.komiunku.BackEnd.Database.MangaRepository.ShelfDates
import com.gabriel.komiunku.settings.DisplaySetting
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

// ========== LIBRARY SELECTION ==========

class LibrarySelectionTest {
    private val books = (1L..40L).map { MangaCatalogueEntry(it, "Book $it", "$it.cbz") }
    private val day = LocalDate.of(2026, 12, 23)

    @Test fun limitsHaveDifferentStepsAndSameMinimum() {
        val row = DisplaySetting.CONTINUE_READING_LIMIT
        val grid = DisplaySetting.SUGGESTIONS_LIMIT
        assertEquals(9, row.defaultValue)
        assertEquals(24, grid.defaultValue)
        assertFalse(row.accepts(3))
        assertTrue(row.accepts(4))
        assertTrue(row.accepts(5))
        assertFalse(grid.accepts(0))
        assertFalse(grid.accepts(30))
        assertTrue(grid.accepts(4))
        assertTrue(grid.accepts(28))
        assertTrue(DisplaySetting.CHAPTERS_PER_PAGE.accepts(1))
    }

    @Test fun shuffleIsStableForTheDayAndIndependentOfScanOrder() {
        val selected = dailySuggestions(books, day, 24)
        assertEquals(24, selected.distinct().size)
        assertEquals(selected, dailySuggestions(books.reversed() + books, day, 24))
        assertNotEquals(selected, dailySuggestions(books, day.plusDays(1), 24))
        assertEquals(2, dailySuggestions(books.take(2), day, 4).size)
    }

    @Test fun oldestRowsRespectNullsTiesAndReadingPrivacy() {
        val dates = mapOf(
            1L to ShelfDates(25, 5, false),
            2L to ShelfDates(null, 2, false),
            3L to ShelfDates(null, null, true),
            4L to ShelfDates(null, 1, false),
            5L to ShelfDates(25, 2, false),
        )
        fun ids(reading: Boolean) = oldestFirst(books.reversed(), dates, reading, 4).map { it.mangaID }
        assertEquals(listOf(2L, 4L, 1L, 5L), ids(true))
        assertEquals(listOf(3L, 4L, 2L, 5L), ids(false))
    }
}
