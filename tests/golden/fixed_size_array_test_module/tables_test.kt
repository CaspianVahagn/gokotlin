// the test file indexes the main file's table, measures it, iterates it and passes it where an IntArray is expected (the slice over the array)
import kotlin.test.*

@Test
fun tableIsIndexed() {
    assertEquals(1, charFlags['5'.code])
    assertEquals(2, flagOf('q'))
    assertEquals(0, charFlags[' '.code])
}

@Test
fun tableIsMeasuredAndPassed() {
    assertEquals(256, charFlags.size)
    assertEquals(10, countFlags(charFlags, 1))
    var sum = 0
    for (f in charFlags) sum += f
    assertEquals(10 + 26 * 2, sum)
}
