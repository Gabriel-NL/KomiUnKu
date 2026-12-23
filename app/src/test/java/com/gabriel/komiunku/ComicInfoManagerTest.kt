package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.ComicInfoManager
import com.gabriel.komiunku.BackEnd.ComicLibrary
import org.junit.Assert.*
import org.junit.Test
import com.gabriel.komiunku.BackEnd.PublicationInfo
import com.gabriel.komiunku.BackEnd.PublicationStatus

class ComicInfoManagerTest {
    private val original = """
        <ComicInfo>
            <Series>Original series</Series>
            <Title>Original title</Title>
            <AlternativeNames><Name>Old alias</Name></AlternativeNames>
            <Summary>Keep me</Summary>
            <Genre>Fantasy</Genre>
            <Chapters>
                <Chapter ID="7" Number="2.10" File="a.cbz"><Name>Nested</Name></Chapter>
            </Chapters>
        </ComicInfo>
    """.trimIndent().encodeToByteArray()

    private fun rescan(bytes: ByteArray) = requireNotNull(
        ComicLibrary.parse(bytes.decodeToString(), mapOf("a.cbz" to "uri")),
    )

    @Test
    fun customTagsOverrideImportsAndPreserveOtherFields() {
        val updated = ComicInfoManager.rewriteTags(
            original,
            setOf(" Adventure ", "ADVENTURE", "", "魔法", "A & B", "one, two"),
        )
        val book = rescan(updated)
        assertEquals(setOf("adventure", "魔法", "a & b", "one, two"), book.tags)
        assertEquals("Keep me", book.description)
        assertEquals(setOf("Old alias"), book.alternativeNames)
        assertEquals("2.10", book.chapters.single().number)
    }

    @Test
    fun clearingAllTagsDoesNotRestoreImportedTags() {
        val imported = original.decodeToString().replace("<Chapters>", "<Tags>Drama</Tags><Chapters>")
            .encodeToByteArray()
        assertEquals(setOf("fantasy", "drama"), rescan(imported).tags)
        val tagged = ComicInfoManager.rewriteTags(imported, setOf("action"))
        val cleared = ComicInfoManager.rewriteTags(tagged, emptySet())
        assertTrue(rescan(cleared).tags.isEmpty())
        val root = ComicInfoManager.parseRoot(cleared.decodeToString())
        assertEquals(1, root.getElementsByTagName("KomiUnKuTags").length)
        assertEquals("Fantasy", root.getElementsByTagName("Genre").item(0).textContent)
        assertEquals("Drama", root.getElementsByTagName("Tags").item(0).textContent)
    }

    @Test
    fun editingNamesPreservesCustomTags() {
        val tagged = ComicInfoManager.rewriteTags(original, setOf("action", "comedy"))
        val renamed = ComicInfoManager.rewriteNames(tagged, "New title", listOf("Alias"))
        assertEquals(setOf("action", "comedy"), rescan(renamed).tags)
    }

    @Test
    fun editingTagsPreservesCustomNames() {
        val renamed = ComicInfoManager.rewriteNames(original, "Custom title", listOf("Alias"))
        val book = rescan(ComicInfoManager.rewriteTags(renamed, setOf("drama")))
        assertEquals("Custom title", book.title)
        assertEquals(setOf("Alias"), book.alternativeNames)
        assertEquals(setOf("drama"), book.tags)
    }

    @Test
    fun editsRoundTripWithoutChangingSourceMetadata() {
        val aliases = listOf("Original series", "進撃の巨人", "Café & tea")
        val saved = ComicInfoManager.rewriteNames(original, "A & B <3", aliases)
        val files = mapOf("a.cbz" to "uri")
        val book = requireNotNull(ComicLibrary.parse(saved.decodeToString(), files))
        assertEquals("A & B <3", book.title)
        assertEquals(aliases.toSet(), book.alternativeNames)
        assertEquals("Keep me", book.description)
        assertEquals(setOf("fantasy"), book.tags)
        assertEquals("2.10", book.chapters.single().number)

        val edited = ComicInfoManager.rewriteNames(saved, "New", emptyList()).decodeToString()
        val root = ComicInfoManager.parseRoot(edited)
        assertEquals("Original series", root.getElementsByTagName("Series").item(0).textContent)
        assertEquals("Original title", root.getElementsByTagName("Title").item(0).textContent)
        assertEquals("Nested", root.getElementsByTagName("Name").item(0).textContent)
        assertEquals(1, root.getElementsByTagName("OfficialName").length)
        val updated = requireNotNull(ComicLibrary.parse(edited, files))
        assertTrue(updated.alternativeNames.isEmpty())
        assertEquals("New", updated.title)
    }

    @Test
    fun databaseFailureRestoresOriginalBytes() {
        var stored = original
        assertThrows(IllegalStateException::class.java) {
            ComicInfoManager.commitMetadata(original, byteArrayOf(1), { stored = it }) {
                assertArrayEquals(byteArrayOf(1), stored)
                error("Simulated database failure")
            }
        }
        assertArrayEquals(original, stored)
    }

    @Test
    fun partialWriteIsRestoredBeforeDatabaseChanges() {
        var stored = original
        assertThrows(IllegalStateException::class.java) {
            ComicInfoManager.commitMetadata(original, byteArrayOf(1), {
                stored = it
                if (it !== original) error("Simulated write failure")
            }) { fail("Unexpected database update") }
        }
        assertArrayEquals(original, stored)
    }

    @Test
    fun repeatedInfoUpdatesKeepOriginalFieldsAndClearEmptyProperties() {
        val info = PublicationInfo("A & <B>", "C", PublicationStatus.HIATUS)
        val first = ComicInfoManager.rewriteInfo(original, info, "One\nTwo")
        assertEquals(info, rescan(first).info)
        assertEquals("One\nTwo", rescan(first).description)
        val second = ComicInfoManager.rewriteInfo(first, info.copy(artist = ""), "  ")
        val book = rescan(second)
        assertEquals("", book.info.artist)
        assertNull(book.description)
        assertEquals("Original series", book.title)
        assertEquals(setOf("Old alias"), book.alternativeNames)
        assertEquals(7, book.chapters.single().id)
        assertEquals(1, ComicInfoManager.parseRoot(second.decodeToString()).getElementsByTagName("Writer").length)
        assertEquals(PublicationStatus.UNKNOWN, PublicationStatus.fromXml("unknown-value"))
        for (status in PublicationStatus.entries) {
            assertEquals(status, PublicationStatus.fromDatabase(status.databaseValue))
        }
    }

    @Test
    fun rejectsChapterOutsidePackage() {
        assertThrows(IllegalArgumentException::class.java) {
            ComicLibrary.parse(original.decodeToString().replace("a.cbz", "../a.cbz"), emptyMap())
        }
    }
}
