package text

import kotlin.test.*

class WordsTest {
    @Test
    fun countsWords() {
        assertEquals(3, countWords("a b c"))
        assertEquals(0, countWords(" "))
    }
}
