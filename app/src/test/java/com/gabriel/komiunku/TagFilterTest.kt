package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.ComicLibrary
import com.gabriel.komiunku.ui.Screens.TagMode
import com.gabriel.komiunku.ui.Screens.authorOptions
import com.gabriel.komiunku.ui.Screens.matchesAuthor
import com.gabriel.komiunku.ui.Screens.availableFilters
import com.gabriel.komiunku.ui.Screens.cycle
import com.gabriel.komiunku.ui.Screens.matchesTags
import org.junit.Assert.*
import org.junit.Test
import com.gabriel.komiunku.ui.Screens.matchesQuery
import com.gabriel.komiunku.ui.Screens.searchKey
import com.gabriel.komiunku.ui.Screens.similarity

class TagFilterTest {
    @Test
    fun authorOptionsIgnoreCaseAndBlanksAndKeepOriginalSpelling() {
        val authors = authorOptions(listOf(" Zoe ", "alice", " ", "ALICE", "Zoe"))
        assertEquals(listOf("alice", "Zoe"), authors.values.toList())
        assertEquals(setOf("alice", "zoe"), authors.keys)
    }

    @Test
    fun anyIncludedAuthorMatchesAndExclusionsWorkIndependently() {
        val selection = mapOf("a" to TagMode.INCLUDE, "b" to TagMode.INCLUDE, "c" to TagMode.EXCLUDE)
        assertTrue(selection.matchesAuthor(" A "))
        assertTrue(selection.matchesAuthor("b"))
        assertFalse(selection.matchesAuthor("C"))
        assertFalse(selection.matchesAuthor("d"))
        assertFalse(selection.matchesAuthor(""))

        val remaining = selection.availableFilters(setOf("c", "d"))
        assertTrue(remaining.matchesAuthor("d"))
        assertTrue(remaining.matchesAuthor(""))
        assertFalse(remaining.matchesAuthor("c"))
        assertTrue(remaining.cycle("c").matchesAuthor("C"))
    }

    @Test
    fun removingLastUseOfTagClearsOnlyItsFilter() {
        val selection = mapOf("adventure" to TagMode.INCLUDE, "drama" to TagMode.EXCLUDE)
        val remaining = selection.availableFilters(setOf("drama", "fantasy"))
        assertEquals(mapOf("drama" to TagMode.EXCLUDE), remaining)
        assertTrue(remaining.matchesTags(setOf("fantasy")))
        assertTrue(remaining.availableFilters(emptySet()).isEmpty())
    }

    @Test
    fun draftCyclesWithoutChangingAppliedSelection() {
        val applied = emptyMap<String, TagMode>()
        val include = applied.cycle("a")
        val exclude = include.cycle("a")
        assertTrue(applied.isEmpty())
        assertEquals(TagMode.INCLUDE, include["a"])
        assertEquals(TagMode.EXCLUDE, exclude["a"])
        assertEquals(applied, exclude.cycle("a"))
        assertTrue(exclude.matchesTags(emptySet()))
        assertFalse(include.matchesTags(emptySet()))
        assertTrue(applied.matchesTags(emptySet()))
    }

    @Test
    fun requiresAllIncludedTagsAndRejectsExcludedTags() {
        val filter = mapOf("a" to TagMode.INCLUDE, "b" to TagMode.INCLUDE, "c" to TagMode.EXCLUDE)
        assertTrue(filter.matchesTags(setOf("a", "b", "d")))
        assertFalse(filter.matchesTags(setOf("a")))
        assertFalse(filter.matchesTags(setOf("a", "b", "c")))
    }

    @Test
    fun mergesGenreAndTagsIgnoringCaseAndBlanks() {
        val xml = """
            <ComicInfo>
                <Genre>Drama, Fantasy, </Genre>
                <Tags> fantasy; DRAMA; Mystery</Tags>
                <Chapters><Chapter ID="1" Number="1" File="a.cbz"/></Chapters>
            </ComicInfo>
        """
        val book = ComicLibrary.parse(xml, mapOf("a.cbz" to "a"))
        assertEquals(setOf("drama", "fantasy", "mystery"), book?.tags)
    }

    @Test
    fun searchAndSimilarityHandleUnicodeAndEmptyTags() {
        val aliases = listOf("Caf\u00e9", "\u65e5\u672c")
        org.junit.Assert.assertTrue(matchesQuery("Official", aliases, " CAFE\u0301 ".searchKey()))
        org.junit.Assert.assertTrue(matchesQuery("Official", aliases, "\u65e5".searchKey()))
        org.junit.Assert.assertTrue(matchesQuery("Official", aliases, "OFF".searchKey()))
        org.junit.Assert.assertFalse(matchesQuery("Official", aliases, "zzz"))
        org.junit.Assert.assertEquals(0.0, similarity(emptySet(), emptySet()), 0.0)
        org.junit.Assert.assertEquals(0.5, similarity(setOf("a", "b"), setOf("a")), 0.0)
    }
}
