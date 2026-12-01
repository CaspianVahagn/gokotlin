package gokotlin.goast

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VersionTest {
    @Test
    fun versionStartsWithPocLine() {
        assertTrue(GoktVersion.VERSION.startsWith("0.1.0"), GoktVersion.VERSION)
    }
}
