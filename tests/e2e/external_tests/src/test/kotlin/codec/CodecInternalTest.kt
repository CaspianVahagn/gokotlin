package codec

import kotlin.test.*

/** Exported by the Go test package of `codec`, so the external tests see it (Go's `export_test.go`). */
fun helperFrame(): Frame = Frame(7, "hello")

private const val LONG = 3

class CodecInternalTest {
    @Test
    fun seesTheInternals() {
        assertEquals(LONG, checksum("abc"))
    }
}

@Test
fun checkSize() {
    assertEquals(7, size(helperFrame()))
}
