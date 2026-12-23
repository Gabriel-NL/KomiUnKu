package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.ComicLibrary
import com.gabriel.komiunku.BackEnd.Database.ChapterData
import com.gabriel.komiunku.BackEnd.Database.ReadingPlan
import org.junit.Assert.*
import org.junit.Test

// ========== TESTS ==========

class ReadingPlanTest {
    private val chapters = (1..134).map { ChapterData(it, "file-$it", it <= 4) }
    private val plan = ReadingPlan(chapters, 2, 17)

    @Test
    fun rereadingPreservesEarliestUnread() {
        assertEquals(1, plan.first!!.chapter.chapterID)
        assertEquals(5, plan.lastUnread!!.chapter.chapterID)
        assertEquals(2, plan.resume!!.chapter.chapterID)
        assertEquals(17, plan.resume!!.page)
    }

    @Test
    fun pagingUsesConfiguredSizeAndDirection() {
        assertEquals(14, plan.pageCount(10))
        assertEquals(7, plan.pageCount(20))
        assertEquals(134, plan.page(0, 10, true).first().chapterID)
        assertEquals(4, plan.page(13, 10, false).size)
        assertEquals(1, plan.page(13, 10, true).last().chapterID)
    }

    @Test
    fun manifestOrderAndLabelsAreIndependentOfStableIDs() {
        val xml = """
            <ComicInfo><Series>Example</Series><Chapters>
                <Chapter ID="9" Number="2.10" File="a.cbz"/>
                <Chapter ID="5" Number="Special" File="missing.cbz"/>
                <Chapter ID="7" Number="2.1" File="b.cbz"/>
                <Chapter ID="1" Number="Extra" File="c.cbz"/>
            </Chapters></ComicInfo>
        """
        val files = mapOf("a.cbz" to "a", "b.cbz" to "b", "c.cbz" to "c")
        val (title, entries) = requireNotNull(ComicLibrary.parse(xml, files))
        assertEquals("Example", title)
        assertEquals(listOf("2.10", "2.1", "Extra"), entries.map { it.number })
        val ordered = ReadingPlan(entries.map {
            ChapterData(it.id, it.location, it.id == 9, it.number)
        }, 1, 14)
        assertEquals(9, ordered.first!!.chapter.chapterID)
        assertEquals(7, ordered.lastUnread!!.chapter.chapterID)
        assertEquals("Extra", ordered.resume!!.chapter.chapterNumber)
        assertEquals(14, ordered.resume!!.page)
        assertEquals(listOf(1, 7, 9), ordered.page(0, 3, true).map { it.chapterID })
        assertNull(ComicLibrary.parse("<ComicInfo/>", files))
        assertThrows(IllegalArgumentException::class.java) {
            ComicLibrary.parse(xml.replace("ID=\"7\"", "ID=\"9\""), files)
        }
    }

    @Test
    fun unavailableTargetsAreDisabled() {
        val empty = ReadingPlan(emptyList(), null, null)
        assertNull(empty.first)
        assertNull(empty.resume)
        assertEquals(0, empty.pageCount(10))
        val finished = ReadingPlan(chapters.take(4), 5, 1)
        assertNull(finished.lastUnread)
        assertNull(finished.resume)
    }
}
