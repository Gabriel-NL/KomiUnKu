package com.gabriel.komiunku.BackEnd.Versioning

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

// ========== TIMELINE TESTS ==========

class VersioningTest {
    private val start = "2026-12-23T10:00:00-03:00"
    private val later = "2026-12-23T15:00:00-03:00"
    private val next = "2026-12-24T10:00:00-03:00"
    private fun delta(a: String, b: String, at: String = start) =
        Delta(Field(582, "OfficialName"), listOf(a), listOf(b), at)
    private val monday = nextVersion(emptyList(), listOf(delta("A", "B")), start)
    private val tuesday = nextVersion(listOf(monday), listOf(delta("B", "A", next)), next)
    private val year = Report("root", "YEARLY", "2026", "2027-01-01T00:00:00-03:00",
        listOf(monday, tuesday), start, "America/Fortaleza")
    private val month = year.copy(type = "MONTHLY", period = "2026-12")
    private val daily = year.copy(type = "DAILY", period = "2026-12-23", history = listOf(monday))

    @Test fun calendarBoundaries() {
        val first = LocalDate.parse("2026-12-23")
        assertTrue(closedMonths(first, first.withDayOfMonth(31)).isEmpty())
        assertEquals(listOf("2026-12"), closedMonths(first, LocalDate.parse("2027-01-01")).map { it.toString() })
        assertEquals(2, closedMonths(first, LocalDate.parse("2027-02-15")).size)
    }

    @Test fun dailyEditsSquashAndCancel() {
        val changed = nextVersion(listOf(monday), listOf(delta("B", "C", later)), later)
        assertEquals(1L, changed.id)
        assertEquals(listOf(delta("A", "C", later)), changed.changes)
        assertTrue(nextVersion(listOf(monday), listOf(delta("B", "A", later)), later).changes.isEmpty())
    }

    @Test fun zeroNetYearStillRestoresIndividualDays() {
        assertTrue(squash(year.history.flatMap { it.changes }).isEmpty())
        val archived = parseReport(year.xml())
        for (sources in listOf(listOf(archived), listOf(month), listOf(daily, month, archived))) {
            assertEquals(listOf(delta("A", "B", next)), rollback(timeline(sources), 1, next))
        }
    }

    @Test fun restoreIsReversibleAndSealsDay() {
        val edits = rollback(year.history, 1, next)
        val restored = nextVersion(year.history, edits, next, 1)
        val history = year.history + restored
        assertEquals(listOf(delta("B", "A", next)), rollback(history, 2, next))
        assertEquals(4L, nextVersion(history, listOf(delta("B", "C")), next).id)
    }

    @Test fun cleanupRequiresExactCoverage() {
        assertTrue(covers(year, daily))
        assertTrue(covers(month, daily))
        assertTrue(covers(year, month))
        assertFalse(covers(year.copy(history = listOf(tuesday)), daily))
        assertFalse(covers(year, daily.copy(library = "foreign")))
        assertFalse(covers(year, daily.copy(history = listOf(monday.copy(updated = later)))))
        assertFalse(covers(year, daily.copy(type = "RESTORE")))
    }

    @Test fun rejectsCorruptionAndGaps() {
        assertThrows(IllegalStateException::class.java) { parseReport(year.xml().replace(">B<", ">C<")) }
        assertThrows(IllegalStateException::class.java) { timeline(listOf(year.copy(history = listOf(tuesday)))) }
        assertThrows(IllegalStateException::class.java) { squash(listOf(delta("A", "B"), delta("C", "D"))) }
    }

    @Test fun xmlPreservesMissingAndEmptyValues() {
        val changes = listOf(delta("<&>\r\n", "B"),
            Delta(Field(582, "Tags"), null, emptyList(), start))
        val report = daily.copy(history = listOf(monday.copy(changes = changes)))
        assertEquals(report, parseReport(report.xml()))
    }

    @Test fun changedSelectionDeletesNothing() {
        val files = mutableMapOf("annual" to "a", "day1" to "1", "day2" to "2")
        val expected = files.toMap()
        files["day2"] = "modified"
        assertThrows(IllegalStateException::class.java) {
            removeVerified("annual", listOf("day1", "day2"), expected, files::getValue) {
                files.remove(it) != null
            }
        }
        assertEquals(expected.keys, files.keys)
    }

    @Test fun deniedDeletionLeavesArchiveAndRemainingDays() {
        val files = mutableMapOf("annual" to "a", "day1" to "1", "day2" to "2", "day3" to "3")
        assertThrows(IllegalStateException::class.java) {
            removeVerified("annual", listOf("day1", "day2", "day3"), files.toMap(), files::getValue) {
                it != "day2" && files.remove(it) != null
            }
        }
        assertEquals(setOf("annual", "day2", "day3"), files.keys)
    }
}
