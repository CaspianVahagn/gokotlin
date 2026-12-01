package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QuoteTest {
    @Test
    fun asciiAndEscapes() {
        assertEquals("\"a\\tb\\\"c\\\\d\\n\"", BasicLit.quote("a\tb\"c\\d\n"))
        assertEquals("\"\\x01\\x7f\"", BasicLit.quote("\u0001\u007f"))
    }

    @Test
    fun bmpCharactersUseUnicodeEscape() {
        assertEquals("\"\\u00fc\\u4e2d\"", BasicLit.quote("\u00fc\u4e2d"))
    }

    @Test
    fun surrogatePairIsOneCodePoint() {
        // U+1F600 is the UTF-16 pair D83D DE00; Go has no `\ud83d`, it needs `\U0001f600`
        assertEquals("\"\\U0001f600\"", BasicLit.quote("\uD83D\uDE00"))
        assertEquals("\"x\\U0001f600y\"", BasicLit.quote("x\uD83D\uDE00y"))
    }

    @Test
    fun loneSurrogateIsDetectedAndRejected() {
        for (s in listOf("\uD83D", "\uDE00", "a\uDE00\uD83D", "\uD83Dx")) {
            assertTrue(BasicLit.hasLoneSurrogate(s), s)
            assertThrows<IllegalArgumentException> { BasicLit.quote(s) }
        }
        assertFalse(BasicLit.hasLoneSurrogate("\uD83D\uDE00"))
        assertFalse(BasicLit.hasLoneSurrogate("plain"))
    }
}
