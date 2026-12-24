package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.*
import com.gabriel.komiunku.BackEnd.Versioning.*
import com.gabriel.komiunku.BackEnd.Updates.localRows
import org.junit.Assert.*
import org.junit.Test

class MangaMergeTest {
    private val xml = """<ComicInfo><OfficialName>Keep</OfficialName><Summary>Original</Summary>
        <Chapters><Chapter ID="8" Number="1" File="a.cbz"/>
        <Chapter ID="4" Number="5" File="b.cbz"/></Chapters></ComicInfo>"""
    private val chapters = listOf(ChapterFile(8, "1", "a", "a"), ChapterFile(4, "5", "b", "b"))
    private val target = LibraryBook("Keep", "folder", chapters)
    private val source = LibraryBook(
        "Extra", "incoming", listOf(ChapterFile(42, "9", "z", "z")),
        tags = setOf("Mystery"), alternativeNames = setOf("Special", "Keep"),
    )

    @Test fun numbersUseMaximumAndAllowGaps() {
        assertEquals("6", suggestChapter(listOf("1", "5", "2")))
        assertEquals(1, insertionIndex(listOf("1", "5"), "3"))
        assertThrows(IllegalArgumentException::class.java) { insertionIndex(listOf("3"), "03.0") }
        assertThrows(IllegalArgumentException::class.java) { insertionIndex(listOf("3"), "../4") }
        assertEquals("", suggestChapter(listOf("Special")))
    }

    @Test fun rejectDuplicateAndUnavailableHashes() {
        assertThrows(IllegalArgumentException::class.java) { checkUniqueContent(chapters, "b") }
        assertThrows(IllegalArgumentException::class.java) { checkUniqueContent(chapters, null) }
        checkUniqueContent(chapters, "x")
    }

    private fun result(options: MergeOptions): ComicManifest {
        val merged = mergeXml(xml.toByteArray(), target, source, options, 9)
        return checkNotNull(ComicLibrary.parse(merged.decodeToString(), mapOf(
            "a.cbz" to "a", "b.cbz" to "b", "Chapter ${options.number}.cbz" to "z",
        )))
    }

    @Test fun rejectMultipleSourceChapters() {
        assertThrows(IllegalArgumentException::class.java) {
            mergeXml(xml.toByteArray(), target, source.copy(chapters = chapters), MergeOptions("6"), 9)
        }
    }

    @Test fun defaultPreservesMetadataAndIDs() {
        val options = MergeOptions("6")
        assertTrue(options.history)
        val book = result(options)
        assertEquals("Keep", book.title)
        assertEquals("Original", book.description)
        assertEquals(listOf(8, 4, 9), book.chapters.map { it.id })
        assertTrue(book.tags.isEmpty() && book.alternativeNames.isEmpty())
    }

    @Test fun optionalMetadataAndInsertion() {
        val book = result(MergeOptions("3", tags = true, aliases = true, title = true))
        assertEquals(listOf(8, 9, 4), book.chapters.map { it.id })
        assertEquals(setOf("mystery"), book.tags)
        assertEquals(setOf("Special", "Extra"), book.alternativeNames)
        assertEquals(setOf("Extra"), result(MergeOptions("3", title = true)).alternativeNames)
    }

    @Test fun permanentEventSurvivesCompilationAndDoesNotRestoreSource() {
        val at = "2026-12-23T10:00:00Z"
        val original = Delta(Field(2, "Tags"), emptyList(), listOf("mystery"), at)
        val event = Delta(Field(1, "Merge:2:abc"), null, listOf("Extra → Keep"), at)
        val tags = original.copy(key = Field(1, "Tags"))
        val history = listOf(Version(1, "DAILY", at, at, listOf(original, event, tags)))
        val report = Report("library", "MONTHLY", "2026-12", at, history, at, "UTC")
        assertEquals(report, parseReport(report.xml()))
        assertEquals(listOf(tags.copy(before = tags.after, after = tags.before)), rollback(history, 0, at))
        val rows = localRows("library", history, mapOf(1L to "Keep"), emptySet())
        assertTrue(rows.single { it.mangaID == 1L }.summary.contains("Chapter added"))
    }
}
