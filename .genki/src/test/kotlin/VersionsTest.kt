import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Test
fun theLatestReleaseIsTheHighestTagWithOrWithoutV() {
    assertEquals("0.22.10-alpha", latestRelease(listOf("v0.12.0-alpha", "0.22.9-alpha", "0.22.10-alpha", "rt/v0.99.0-alpha", "nightly")))
    assertEquals("", latestRelease(listOf("rt/v0.1.0")))
}

@Test
fun theNextReleaseIsThePreparedSectionElseTheNextPatch() {
    val changelog = "# Changelog\n\n## Unreleased\n\n- none\n\n## v0.23.0-alpha (2027-01-02)\n\n## v0.22.8-alpha\n"
    assertEquals("0.23.0-alpha", nextRelease("0.22.8-alpha", changelog))
    assertEquals("0.23.1-alpha", nextRelease("0.23.0-alpha", changelog))
    assertEquals("1.0.1", nextRelease("1.0.0", changelog))
    assertEquals("0.23.0-alpha", nextRelease("", changelog))
    assertEquals("", nextRelease("", ""))
}

@Test
fun aVersionMustBeHigherThanTheLatestRelease() {
    assertEquals(null, versionProblem("v0.22.9-alpha", "0.22.8-alpha"))
    assertEquals(null, versionProblem("0.22.8", "0.22.8-alpha"))
    assertEquals(null, versionProblem("0.0.1", ""))
    assertEquals("0.22.8-alpha is released already", versionProblem("v0.22.8-alpha", "0.22.8-alpha"))
    assertEquals("0.9.0-alpha is not higher than the latest release 0.22.8-alpha", versionProblem("0.9.0-alpha", "0.22.8-alpha"))
}

@Test
fun versionsFollowSemanticVersioning() {
    val ordered = listOf("1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta", "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0", "1.0.1-alpha", "1.10.0")
    for (i in 1 until ordered.size) {
        assertTrue(compareVersions(ordered[i - 1], ordered[i]) < 0, ordered[i])
        assertTrue(compareVersions(ordered[i], ordered[i - 1]) > 0, ordered[i])
    }
}
