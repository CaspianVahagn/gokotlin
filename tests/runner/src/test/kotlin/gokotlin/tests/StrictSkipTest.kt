package gokotlin.tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** P-05: the strict SKIP switch of the CLI entries (env only; the runAll methods keep SKIP). */
class StrictSkipTest {
    @ParameterizedTest(name = "env {0} -> strict {1}")
    @CsvSource(
        // explicit switch wins over CI
        "GOKT_STRICT_SKIP=1, true",
        "GOKT_STRICT_SKIP=true, true",
        "GOKT_STRICT_SKIP=0, false",
        "GOKT_STRICT_SKIP=false, false",
        // without the switch, CI decides
        "CI=woodpecker, true",
        "CI=true, true",
        "CI=0, false",
        "CI=false, false",
        "CI=, false",
        "NOTHING=1, false",
    )
    fun `the environment decides`(entry: String, strict: Boolean) {
        val (k, v) = entry.split("=", limit = 2).map { it.trim() }
        assertEquals(strict, StrictSkip.enabled(mapOf(k to v)), entry)
    }

    @Test
    fun `an explicit switch overrides CI`() {
        assertFalse(StrictSkip.enabled(mapOf("CI" to "woodpecker", "GOKT_STRICT_SKIP" to "0")))
        assertTrue(StrictSkip.enabled(mapOf("GOKT_STRICT_SKIP" to "1")))
    }

    @Test
    fun `strict turns every SKIP into a FAIL that keeps its reason`() {
        val results = listOf(
            CaseResult("a", Status.SKIP, null, "skip", "dlv not found"),
            CaseResult("b", Status.PASS, null, "stdout"),
            CaseResult("c", Status.FAIL, FailKind.VET, "vet", "boom"),
        )
        val strict = StrictSkip.apply(results, strict = true)
        assertEquals(Status.FAIL, strict[0].status)
        assertEquals(FailKind.STRICT_SKIP, strict[0].kind)
        assertTrue("dlv not found" in strict[0].detail, strict[0].detail)
        assertEquals(Status.PASS, strict[1].status)
        assertEquals(FailKind.VET, strict[2].kind)
        assertTrue("FAIL (strict skip)" in GoldenRunner.summary(strict.take(1)))
    }

    @Test
    fun `without strict the results are unchanged`() {
        val results = listOf(CaseResult("a", Status.SKIP, null, "skip", "dlv not found"))
        assertTrue(StrictSkip.apply(results, strict = false) === results)
    }
}
