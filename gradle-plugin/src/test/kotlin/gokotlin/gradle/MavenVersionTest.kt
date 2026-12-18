package gokotlin.gradle

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

/** ADR-0037 (P-95): the Maven version a pin names, the same rule as the launcher's `mavenVersionOf`. */
class MavenVersionTest {
    @Test
    fun `a version below 0_13_0-alpha has the v of its tag, one from there on has none`() {
        assertEquals("v0.9.0", mavenVersionOf("0.9.0"))
        assertEquals("v0.2.0-alpha.4", mavenVersionOf("v0.2.0-alpha.4"))
        assertEquals("0.13.0-alpha", mavenVersionOf("0.13.0-alpha"))
        assertEquals("0.13.0-alpha", mavenVersionOf("v0.13.0-alpha"))
        assertEquals("0.13.0", mavenVersionOf("0.13.0"))
        assertEquals("1.0.0", mavenVersionOf("1.0.0"))
        assertEquals("0.0.0-dry.1", mavenVersionOf("0.0.0-dry.1"))
        assertEquals("v0.13.0-alpha", goModuleVersionOf("0.13.0-alpha"))
    }
}
