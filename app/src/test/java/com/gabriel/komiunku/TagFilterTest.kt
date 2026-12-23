package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.ComicLibrary
import com.gabriel.komiunku.ui.Screens.TagMode
import com.gabriel.komiunku.ui.Screens.cycle
import com.gabriel.komiunku.ui.Screens.matchesTags
import org.junit.Assert.*
import org.junit.Test

class TagFilterTest {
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
}
