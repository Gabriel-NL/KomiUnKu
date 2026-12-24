package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.finishPurge
import org.junit.Assert.*
import org.junit.Test

class BinOperationsTest {
    @Test fun databaseFailureLeavesFilesAndPreferencesUntouched() {
        val calls = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            finishPurge(false, { calls.add("transaction"); error("rollback") },
                { calls.add("files") }, { calls.add("preferences") })
        }
        assertEquals(listOf("transaction"), calls)
    }

    @Test fun providerFailureKeepsJournalAndExplicitRetrySkipsDatabase() {
        val calls = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            finishPurge(false, { calls.add("commit") },
                { calls.add("failure"); error("provider unavailable") }, { calls.add("preferences") })
        }
        finishPurge(true, { error("already committed") },
            { calls.add("files") }, { calls.add("preferences") })
        assertEquals(listOf("commit", "failure", "files", "preferences"), calls)
    }
}
