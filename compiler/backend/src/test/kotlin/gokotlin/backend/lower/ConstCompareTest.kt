package gokotlin.backend.lower

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ConstCompareTest {
    @Test
    fun `comparison is 64-bit, never truncated to 32 bits`() {
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.LT, 2147483647L, 2147483648L))
        assertEquals(false, ConstCompare.compare(ConstCompare.Op.GE, 2147483647L, 2147483648L))
        // 4294967296 would be 0 as a 32-bit value
        assertEquals(false, ConstCompare.compare(ConstCompare.Op.EQ, 4294967296L, 0L))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.GT, 4294967296L, 0L))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.LT, Int.MAX_VALUE, Int.MAX_VALUE.toLong() + 1))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.LT, 1L, 2147483648L))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.LT, -2147483649L, -2147483648L))
    }

    @Test
    fun `chars compare by code, booleans only for equality, mixed kinds are undecided`() {
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.LT, 'a', 'b'))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.EQ, true, true))
        assertEquals(false, ConstCompare.compare(ConstCompare.Op.EQ, true, false))
        assertNull(ConstCompare.compare(ConstCompare.Op.LT, true, false))
        assertNull(ConstCompare.compare(ConstCompare.Op.EQ, 'a', 97L))
    }

    @Test
    fun `null and strings are decided for equality only`() {
        assertEquals(false, ConstCompare.compare(ConstCompare.Op.EQ, "strings", ConstCompare.NULL))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.EQ, ConstCompare.NULL, ConstCompare.NULL))
        assertEquals(true, ConstCompare.compare(ConstCompare.Op.EQ, "a", "a"))
        assertNull(ConstCompare.compare(ConstCompare.Op.LT, "a", "b"))
    }
}
