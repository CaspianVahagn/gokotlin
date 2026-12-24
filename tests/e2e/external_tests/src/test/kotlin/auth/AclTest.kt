@file:GoExternalTest

package auth

import config.acl
import gokotlin.GoExternalTest
import kotlin.test.*

class AclTest {
    @Test
    fun adminsAreAllowed() {
        val a = acl {
            admin("root")
            guest("eve")
        }
        assertTrue(a.allows("root"))
        assertFalse(a.allows("eve"))
    }
}
