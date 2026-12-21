package gokotlin.backend.lower

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** P-440: the constant folding of `last` and `count()` of a stepped range equals walking the progression element by element, as Kotlin's iterator does. */
class RangeValueFoldTest {
    /** The elements of `start`, `start + step`, ... that do not pass `end`, walked one by one. */
    private fun walk(start: Long, end: Long, step: Long): List<Long> {
        val out = ArrayList<Long>()
        var i = start
        while (if (step > 0) i <= end else i >= end) {
            out += i
            i += step
        }
        return out
    }

    @Test
    fun `last and count equal the walked progression`() {
        for (start in -12L..12L) for (end in -12L..12L) for (s in 1L..6L) for (step in listOf(s, -s)) {
            val elements = walk(start, end, step)
            val what = "start=$start end=$end step=$step"
            assertEquals(elements.size.toLong(), progressionSize(start, end, step), what)
            // Kotlin: an empty progression keeps its end as `last`
            assertEquals(elements.lastOrNull() ?: end, progressionLast(start, end, step), what)
        }
    }

    @Test
    fun `the examples of the ticket`() {
        assertEquals(10L, progressionLast(1, 10, 3))
        assertEquals(7L, progressionLast(1, 9, 3))
        assertEquals(2L, progressionLast(10, 1, -4))
    }

    @Test
    fun `no overflow at the limits of 64 bits`() {
        assertEquals(Long.MAX_VALUE - 1, progressionLast(Long.MIN_VALUE, Long.MAX_VALUE, 2))
        // 2^64 - 1 is a multiple of 3
        assertEquals(Long.MIN_VALUE, progressionLast(Long.MAX_VALUE, Long.MIN_VALUE, -3))
        assertEquals(Long.MAX_VALUE - 1, progressionLast(Long.MAX_VALUE - 10, Long.MAX_VALUE, 3))
        assertEquals(4L, progressionSize(Long.MAX_VALUE - 10, Long.MAX_VALUE, 3))
        // more elements than an Int (64 bit) holds: not folded (Kotlin's count() throws)
        assertNull(progressionSize(Long.MIN_VALUE, Long.MAX_VALUE, 1))
        assertEquals(Long.MAX_VALUE, progressionSize(0, Long.MAX_VALUE - 1, 1))
    }
}
