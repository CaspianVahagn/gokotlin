package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class IdentTest {
    private val keywords = listOf(
        "break", "case", "chan", "const", "continue", "default", "defer", "else", "fallthrough", "for", "func",
        "go", "goto", "if", "import", "interface", "map", "package", "range", "return", "select", "struct",
        "switch", "type", "var",
    )

    @Test
    fun allTwentyFiveKeywordsAreRejected() {
        assertEquals(25, keywords.size)
        assertEquals(keywords.toSet(), GoNames.KEYWORDS)
        for (k in keywords) {
            val e = assertThrows<IllegalArgumentException>(k) { Ident(k) }
            assertTrue(e.message!!.contains(k))
        }
    }

    @Test
    fun invalidIdentifiersAreRejected() {
        for (bad in listOf("", "1a", "a-b", "a b", "a.b", "a\n")) assertThrows<IllegalArgumentException>(bad) { Ident(bad) }
    }

    @Test
    fun validAndPredeclaredIdentifiersPass() {
        for (ok in listOf("x", "_", "_t1", "fmt", "nil", "len", "Println", "größe", "any", "string")) Ident(ok)
    }

    @Test
    fun keywordsAreRejectedElsewhere() {
        assertThrows<IllegalArgumentException> { Selector(id("x"), "type") }
        assertThrows<IllegalArgumentException> { FuncDecl(null, "func", body = Block()) }
        assertThrows<IllegalArgumentException> { Param("range", INT) }
        assertThrows<IllegalArgumentException> { GoType.Named(null, "map") }
    }
}
