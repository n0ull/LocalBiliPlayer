package app.n0ull140.localbiliplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FileSizeFormatTest {
    @Test
    fun formatFileSizeUsesDecimalUnitsWithOneDecimal() {
        assertEquals("0 B", formatFileSize(0L))
        assertEquals("999 B", formatFileSize(999L))
        assertEquals("1.0 KB", formatFileSize(1_000L))
        assertEquals("85.3 KB", formatFileSize(85_297L))
        assertEquals("97.6 MB", formatFileSize(97_605_110L))
        assertEquals("745.2 MB", formatFileSize(745_192_351L))
        assertEquals("3.3 GB", formatFileSize(3_250_100_000L))
    }
}
