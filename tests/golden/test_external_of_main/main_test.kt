// P-748: refused at the annotation, although the test uses nothing of `main`
@file:GoExternalTest

import gokotlin.GoExternalTest
import kotlin.test.Test
import kotlin.test.assertEquals

class M {
    @Test
    fun m() {
        assertEquals(1, 1)
    }
}
