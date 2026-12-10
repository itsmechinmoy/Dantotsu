package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageMapperTest {

    @Test
    fun getLanguageName_knownCodes() {
        assertEquals("English", LanguageMapper.getLanguageName("en"))
        assertEquals("Japanese", LanguageMapper.getLanguageName("ja"))
        assertEquals("Multi", LanguageMapper.getLanguageName("all"))
    }

    @Test
    fun getLanguageCode_roundTripsKnownNames() {
        assertEquals("en", LanguageMapper.getLanguageCode("English"))
        assertEquals("ja", LanguageMapper.getLanguageCode("Japanese"))
    }
}
