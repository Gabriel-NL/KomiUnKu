package com.gabriel.komiunku

import com.gabriel.komiunku.BackEnd.MangaCover
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaCoverTest {
    @Test
    fun preservesAspectRatioWithinThumbnailBounds() {
        assertEquals(360 to 540, MangaCover.dimensions(1440, 2160))
        assertEquals(270 to 540, MangaCover.dimensions(1000, 2000))
        assertEquals(360 to 180, MangaCover.dimensions(2000, 1000))
    }

    @Test
    fun avoidsUpscalingAndZeroDimensions() {
        assertEquals(120 to 180, MangaCover.dimensions(120, 180))
        assertEquals(1 to 540, MangaCover.dimensions(1, 5000))
    }
}
