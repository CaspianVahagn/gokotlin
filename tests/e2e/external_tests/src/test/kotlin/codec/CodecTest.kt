@file:GoExternalTest

package codec

import gokotlin.GoExternalTest
import kotlin.test.*
import testkit.sampleFrame
import testkit.wireFrame

class CodecTest {
    @Test
    fun roundTrip() {
        val f = decode(wireFrame("x"))
        assertEquals(sampleFrame().kind, f.kind)
        assertEquals("x", f.body)
    }

    @Test
    fun sharedHelperOfTheInternalTests() {
        assertEquals("7:hello", encode(helperFrame()))
        assertEquals(7, size(helperFrame()))
    }
}

@Test
fun `check size`() {
    assertEquals(14, size(sampleFrame(), 2))
}
