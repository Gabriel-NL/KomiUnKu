package com.gabriel.komiunku.BackEnd.Updates

import com.gabriel.komiunku.BackEnd.Versioning.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

// ========== UPDATE FEED ==========

class UpdatesTest {
    private val early = "2026-12-23T10:00:00-03:00"
    private val late = "2026-12-23T14:30:10-03:00"
    private val titles = mapOf(1L to "B", 2L to "A")
    private val edit = Delta(Field(1, "Writer"), null, listOf("Name"), early)
    private val first = Version(1, "DAILY", early, late, listOf(edit,
        edit.copy(key = Field(2, "Summary"), at = late)))
    private val local = localRows("root", listOf(first), titles, emptySet())
    private val release = Release(1L, "source", "a", Instant.parse("2026-12-23T17:30:10Z"), false)

    @Test fun groupsAcrossRevisionsUsingIndividualTimes() {
        val second = Version(2, "RESTORE", late, late, listOf(edit.copy(at = late)))
        val rows = localRows("root", listOf(first, second), titles, emptySet())
        assertEquals(2, rows.size)
        assertEquals(listOf(2L, 1L), rows.first().revisions.map { it.id })
        assertEquals("23/12/2026 13:00:00", displayTime(local.first().changedAt, ZoneOffset.UTC))
        assertEquals(2L, visibleRows(local, true, true).first().mangaID)
    }

    @Test fun dismissalSurvivesReloadAndAllowsSameDayEdit() {
        val hidden = local.first().tokens()
        assertEquals(2L, localRows("root", listOf(first), titles, hidden).single().mangaID)
        val changed = first.copy(changes = listOf(edit.copy(at = late)))
        assertEquals(1L, localRows("root", listOf(changed), titles, hidden).single().mangaID)
        assertEquals(2, localRows("other", listOf(first), titles, hidden).size)
    }

    @Test fun onlineDeduplicatesAndDismissalLeavesFutureRelease() {
        val releases = listOf(release, release, release.copy(chapterID = "b"),
            release.copy(chapterID = "c"), release.copy(chapterID = "d", read = true))
        val row = onlineRows("root", releases, titles) { emptySet() }.single()
        assertEquals("3 chapters unread", row.summary)
        val fresh = onlineRows("root", releases + release.copy(chapterID = "e"), titles) { row.tokens() }
        assertEquals("1 chapter unread", fresh.single().summary)
    }

    @Test fun independentFiltersAndTieBreaks() {
        val rows = local + onlineRows("root", listOf(release), titles) { emptySet() }
        assertEquals(3, visibleRows(rows, true, true).map { it.key }.distinct().size)
        assertEquals("A", visibleRows(rows, true, true).first().title)
        assertEquals(2, visibleRows(rows, true, false).size)
        assertEquals(1, visibleRows(rows, false, true).size)
        assertTrue(visibleRows(rows, false, false).isEmpty())
    }
}
