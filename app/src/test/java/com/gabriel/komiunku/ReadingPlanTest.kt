package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.ComicLibrary
import com.gabriel.komiunku.BackEnd.Database.ChapterData
import com.gabriel.komiunku.BackEnd.Database.ReadingPlan
import org.junit.Assert.*
import org.junit.Test

// ========== TESTS ==========

class ReadingPlanTest {
    @Test
    fun alternativeNamesPreserveSpellingAndIgnoreBlanksDuplicatesAndNestedNames() {
        fun parse(names: String): Set<String> {
            val xml = """
                <ComicInfo>
                    $names
                    <Chapters>
                        <Chapter ID="1" Number="1" File="a.cbz">
                            <AlternativeNames><Name>Chapter only</Name></AlternativeNames>
                        </Chapter>
                    </Chapters>
                </ComicInfo>
            """
            return requireNotNull(ComicLibrary.parse(xml, mapOf("a.cbz" to "a"))).alternativeNames
        }
        assertTrue(parse("").isEmpty())
        val names = parse(
            """
            <AlternativeNames>
                <Name>  A &amp; B </Name><Name>A &amp; B</Name><Name> </Name>
                <Name>進撃の巨人</Name><Name>Ataque dos Titãs</Name>
                <Other><Name>Unrelated</Name></Other>
            </AlternativeNames>
            """,
        )
        assertEquals(setOf("A & B", "進撃の巨人", "Ataque dos Titãs"), names)
    }

    @Test
    fun readsOnlyMangaSummaryAndTreatsBlankTextAsMissing() {
        fun description(summary: String): String? {
            val xml = """
                <ComicInfo>
                    <Chapters>
                        <Chapter ID="1" Number="1" File="a.cbz"><Summary>Chapter only</Summary></Chapter>
                    </Chapters>
                    $summary
                </ComicInfo>
            """
            return requireNotNull(ComicLibrary.parse(xml, mapOf("a.cbz" to "a"))).description
        }
        assertEquals("A & B\nSecond line", description("<Summary>  A &amp; B\nSecond line  </Summary>"))
        assertNull(description("<Summary>   </Summary>"))
        assertNull(description(""))
    }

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

    @Test
    fun chapterDigestUsesPageBoundariesAndIgnoresMetadata() {
        val file = java.io.File.createTempFile("chapter", ".cbz")
        try {
            fun digest(first: String, second: String, metadata: String): String {
                java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
                    for ((name, value) in listOf("a.jpg" to first, "b.jpg" to second, "ComicInfo.xml" to metadata)) {
                        zip.putNextEntry(java.util.zip.ZipEntry(name))
                        zip.write(value.encodeToByteArray())
                        zip.closeEntry()
                    }
                }
                return java.util.zip.ZipFile(file).use {
                    com.gabriel.komiunku.BackEnd.ChapterHash.calculate(it)
                }
            }
            val expected = digest("ab", "c", "old")
            assertEquals(expected, digest("ab", "c", "new"))
            org.junit.Assert.assertNotEquals(expected, digest("a", "bc", "old"))
            org.junit.Assert.assertNotEquals(expected, digest("c", "ab", "old"))
        } finally {
            file.delete()
        }
    }
}
