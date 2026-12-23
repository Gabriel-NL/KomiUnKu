package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.ReaderOptions
import com.gabriel.komiunku.BackEnd.ReadingMode
import org.junit.Assert.assertEquals
import org.junit.Test

// ========== TESTS ==========

class ReaderOptionsTest {
    @Test
    fun edgesFollowReadingDirection() {
        for (mode in ReadingMode.entries) {
            val options = ReaderOptions(mode = mode)
            val forward = if (mode == ReadingMode.RIGHT_TO_LEFT) { -1 } else { 1 }
            assertEquals(forward, options.tapStep(0.9f))
            assertEquals(-forward, options.tapStep(0.1f))
            assertEquals(0, options.tapStep(0.5f))
        }
    }

    @Test
    fun disabledEdgesToggleControls() {
        assertEquals(0, ReaderOptions(tapEdges = false).tapStep(0.95f))
    }
}
