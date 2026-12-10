package ani.dantotsu.util

import org.junit.Assert.assertEquals
import org.junit.Test

class PaginationChipHelperTest {

    @Test
    fun labels_oneLabelPerPage() {
        val names = Array(25) { "Chapter ${it + 1}" }
        val pages = arrayOf(0, 1, 2)
        val labels = PaginationChipHelper.labels(10, names, pages)
        assertEquals(listOf("Ch.1.0 - Ch.10.0", "Ch.11.0 - Ch.20.0", "Ch.21.0 - Ch.25.0"), labels)
    }

    @Test
    fun labels_fallsBackToRawNamesWithoutNumbers() {
        val names = arrayOf("Prologue", "Interlude")
        val labels = PaginationChipHelper.labels(2, names, arrayOf(0))
        assertEquals(listOf("Prologue - Interlude"), labels)
    }

    @Test
    fun labels_emptyPagesGiveNoLabels() {
        assertEquals(emptyList<String>(), PaginationChipHelper.labels(10, emptyArray(), emptyArray()))
    }
}
