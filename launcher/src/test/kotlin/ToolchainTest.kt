import go.os.ModePerm
import go.os.mkdirAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import go.path.filepath.join

private const val SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

class ToolchainTest {
    private fun fakeJdk(version: String): String {
        val home = tempDir()
        mkdirAll(join(home, "bin"), ModePerm)
        writeText(join(home, "bin", javaExecutable()), "#!/bin/sh\n")
        writeText(join(home, "release"), "IMPLEMENTOR=\"Eclipse Adoptium\"\nJAVA_VERSION=\"$version\"\n")
        return home
    }

    @Test
    fun `the major version of a JDK is read from its release file`() {
        assertEquals(25, javaMajor(fakeJdk("25.0.5")))
        assertEquals(25, javaMajor(fakeJdk("25")))
        assertEquals(26, javaMajor(fakeJdk("26-ea")))
        assertEquals(17, javaMajor(fakeJdk("17.0.9")))
        assertEquals(0, javaMajor(tempDir()), "no bin/java: not a JDK")
    }

    @Test
    fun `GOKT_JAVA_HOME that is not a JDK 25 is an error, not a silent fallback`() {
        val s = Settings(tempDir(), true, null, null, fakeJdk("21.0.1"), null)
        val e = assertFailsWith<GoktException> { findJdk(s) }
        assertTrue((e.message ?: "").contains("is not a JDK 25 or newer"))
        val ok = findJdk(Settings(tempDir(), true, null, null, fakeJdk("25.0.5"), null))!!
        assertEquals("GOKT_JAVA_HOME", ok.source)
    }

    @Test
    fun `without a JDK and with downloads off the error says what to do`() {
        // an empty PATH-independent check: ensureJdk with no GOKT_JAVA_HOME may find the machine's JDK, so only the message of the failing branch is checked through findJdk == null
        val s = testSettings(tempDir())
        val found = findJdk(s)
        if (found == null) {
            val e = assertFailsWith<GoktException> { ensureJdk(s) }
            assertTrue((e.message ?: "").contains("downloads are off"))
        }
    }

    @Test
    fun `a classpath manifest is parsed in order and a bad line is rejected`() {
        val text = "# comment\njitpack com.github.CaspianVahagn.gokotlin cli v1.2.3 $SHA\n\ncentral org.jetbrains.kotlin kotlin-stdlib 2.4.21 $SHA\n"
        val entries = parseManifest(text)
        assertEquals(2, entries.size)
        assertEquals("cli-v1.2.3.jar", entries[0].fileName)
        assertEquals("central", entries[1].repo)
        assertFailsWith<GoktException> { parseManifest("jitpack a b c") }
        assertFailsWith<GoktException> { parseManifest("jitpack a b c tooshort") }
        assertFailsWith<GoktException> { parseManifest("# nothing\n") }
    }

    @Test
    fun `artifact URLs follow the Maven layout and GOKT_MAVEN_URL replaces both repositories`() {
        assertEquals("https://jitpack.io/com/github/CaspianVahagn/gokotlin/cli/v1/cli-v1-classpath.txt", manifestUrl(testSettings("h"), "v1"))
        val mirror = Settings("h", true, "http://127.0.0.1:9/m/", null, null, null)
        assertEquals("http://127.0.0.1:9/m/org/jetbrains/kotlin/kotlin-stdlib/2.4.21/kotlin-stdlib-2.4.21.jar", artifactUrl(mavenBase(mirror, "central"), "org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21", ".jar"))
        assertEquals("https://repo1.maven.org/maven2", mavenBase(testSettings("h"), "central"))
    }

    @Test
    fun `versions get their v and Go versions their minor`() {
        assertEquals("v0.2.0", normalizeVersion("0.2.0"))
        assertEquals("v0.2.0-alpha.1", normalizeVersion("v0.2.0-alpha.1"))
        assertEquals(27, goMinor("go1.27.2"))
        assertEquals(27, goMinor("go1.27.2-X:nodwarf5"))
        assertEquals(28, goMinor("go1.28rc1"))
        assertEquals(0, goMinor("devel"))
    }

    @Test
    fun `the project version is the plugin line of build_gradle_kts, else the version of this gokt`() {
        val root = tempDir()
        writeText(join(root, "go.mod"), "module example.com/p\n\ngo 1.27\n")
        assertEquals(GOKT_VERSION, versionFor(root), "no build.gradle.kts")
        writeText(join(root, "build.gradle.kts"), "plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"v9.8.7\"\n}\n")
        assertEquals("v9.8.7", pinnedVersion(root))
        assertEquals("v9.8.7", versionFor(join(root, "src")), "found from a subdirectory")
        writeText(join(root, "build.gradle.kts"), "plugins { id(\"io.github.caspianvahagn.gokotlin\")   version   \"1.0.0\" }\n")
        assertEquals("v1.0.0", pinnedVersion(root))
        writeText(join(root, "build.gradle.kts"), "plugins { kotlin(\"jvm\") }\n")
        assertNull(pinnedVersion(root))
        assertEquals(GOKT_VERSION, versionFor(root))
    }

    @Test
    fun `the project root is the nearest go_mod`() {
        val root = tempDir()
        val deep = join(root, "a", "b")
        mkdirAll(deep, ModePerm)
        assertFalse(findProjectRoot(deep) == root, "no go.mod yet")
        writeText(join(root, "go.mod"), "module x\n")
        assertEquals(absolute(root), findProjectRoot(deep))
    }
}
