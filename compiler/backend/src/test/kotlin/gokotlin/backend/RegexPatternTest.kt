package gokotlin.backend

import gokotlin.backend.lower.RegexPattern
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** P-515: the compiler's scanner of patterns and the one of `rt/regex` pass the same table. */
class RegexPatternTest {
    @Test
    fun patterns() {
        val rows = File("../../rt/regex/testdata/patterns.tsv").readLines().filter { it.isNotEmpty() }
        assertTrue(rows.size > 20)
        for (row in rows) {
            val (pattern, words) = row.split('\t')
            val problem = RegexPattern.problem(pattern)
            if (words.isEmpty()) assertEquals(null, problem, pattern)
            else assertTrue(problem != null && words in problem, "$pattern: $problem")
        }
    }
}
