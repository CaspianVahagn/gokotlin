package gokotlin.cli

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

/** ADR-0037 (P-95): the Maven version a pin names, one rule for the launcher, this CLI and the Gradle plugin. */
class MavenVersionTest {
    @Test
    fun `a pin below 0_13_0-alpha has the v of its tag, one from there on has none`() {
        assertEquals("v0.9.0", BuildInfo.mavenVersionOf("0.9.0"))
        assertEquals("v0.2.0-alpha.4", BuildInfo.mavenVersionOf("v0.2.0-alpha.4"))
        assertEquals("0.13.0-alpha", BuildInfo.mavenVersionOf("0.13.0-alpha"))
        assertEquals("0.13.0-alpha", BuildInfo.mavenVersionOf("v0.13.0-alpha"))
        assertEquals("0.13.0", BuildInfo.mavenVersionOf("0.13.0"))
        assertEquals("1.0.0", BuildInfo.mavenVersionOf("1.0.0"))
        assertEquals("0.0.0-dry.1", BuildInfo.mavenVersionOf("0.0.0-dry.1"))
        assertEquals("v0.13.0-alpha", BuildInfo.goVersionOf("0.13.0-alpha"))
    }
}
