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

class ToolchainTest : TempDirTest() {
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
        assertTrue(e.message!!.contains("is not a JDK 25 or newer"))
        val ok = findJdk(Settings(tempDir(), true, null, null, fakeJdk("25.0.5"), null))!!
        assertEquals("GOKT_JAVA_HOME", ok.source)
    }

    @Test
    fun `without a JDK and with downloads off the error says what to do`() {
        // a fake home, an empty environment and a fake root: nothing of this machine is looked at
        val e = JdkEnv(tempDir(), emptyMap(), "linux", tempDir(), tempDir()) { _, _ -> null }
        val s = testSettings(tempDir())
        assertNull(findJdk(s, e))
        val ex = assertFailsWith<GoktException> { ensureJdk(s, null, e) }
        assertTrue(ex.message!!.contains("downloads are off"))
    }

    @Test
    fun `a classpath manifest is parsed in order and a bad line is rejected`() {
        val text = "# comment\njitpack com.github.CaspianVahagn.gokotlin cli v1.2.3 $SHA\n\ncentral org.jetbrains.kotlin kotlin-stdlib 2.5.0 $SHA\n"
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
        assertEquals("https://jitpack.io/com/github/CaspianVahagn/gokotlin/cli/v1/cli-v1-classpath.jar", manifestUrl(testSettings("h"), "v1"))
        val mirror = Settings("h", true, "http://127.0.0.1:9/m/", null, null, null)
        assertEquals("http://127.0.0.1:9/m/org/jetbrains/kotlin/kotlin-stdlib/2.5.0/kotlin-stdlib-2.5.0.jar", artifactUrl(mavenBase(mirror, "central"), "org.jetbrains.kotlin", "kotlin-stdlib", "2.5.0", ".jar"))
        assertEquals("https://repo1.maven.org/maven2", mavenBase(testSettings("h"), "central"))
    }

    @Test
    fun `Go versions get their v from the Maven version and their minor`() {
        assertEquals("v0.2.0", goVersionOf("0.2.0"))
        assertEquals("v0.2.0-alpha.1", goVersionOf("v0.2.0-alpha.1"))
        assertEquals("v0.13.0-alpha", goVersionOf("0.13.0-alpha"))
        assertEquals(goVersionOf(GOKT_VERSION), GOKT_GO_VERSION)
        assertEquals("v0.9.0", mavenVersionOf("0.9.0"))
        assertEquals("v0.2.0-alpha.4", mavenVersionOf("v0.2.0-alpha.4"))
        assertEquals(GOKT_VERSION, mavenVersionOf(GOKT_VERSION), "the version of this build is exact")
        assertEquals("0.13.0-alpha", mavenVersionOf("0.13.0-alpha"))
        assertEquals("0.13.0-alpha", mavenVersionOf("v0.13.0-alpha"))
        assertEquals("0.13.0", mavenVersionOf("0.13.0"))
        assertEquals("1.0.0", mavenVersionOf("1.0.0"))
        assertEquals("0.0.0-dry.1", mavenVersionOf("0.0.0-dry.1"))

        assertEquals(27, goMinor("go1.27.2"))
        assertEquals(27, goMinor("go1.27.2-X:nodwarf5"))
        assertEquals(28, goMinor("go1.28rc1"))
        assertEquals(0, goMinor("devel"))
    }

    @Test
    fun `the project version is the plugin line of build_gradle_kts, else the version of this gokt`() {
        val root = tempDir()
        writeText(join(root, "go.mod"), "module example.com/p\n\ngo 1.26\n")
        assertEquals(GOKT_VERSION, versionFor(root), "no build.gradle.kts")
        writeText(join(root, "build.gradle.kts"), "plugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"v9.8.7\"\n}\n")
        assertEquals("9.8.7", pinnedVersion(root))
        assertEquals("9.8.7", versionFor(join(root, "src")), "found from a subdirectory")
        writeText(join(root, "build.gradle.kts"), "plugins { id(\"io.github.caspianvahagn.gokotlin\")   version   \"1.0.0\" }\n")
        assertEquals("1.0.0", pinnedVersion(root))
        writeText(join(root, "build.gradle.kts"), "plugins { kotlin(\"jvm\") }\n")
        assertNull(pinnedVersion(root))
        assertEquals(GOKT_VERSION, versionFor(root))
    }

    @Test
    fun `the plugin version may be a variable, an interpolation, a property or a version catalog entry (P-132, Q356)`() {
        val root = tempDir()
        writeText(join(root, "go.mod"), "module example.com/p\n\ngo 1.26\n")
        writeText(join(root, "build.gradle.kts"), "val goktVersion = \"0.3.1\"\nplugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version goktVersion\n}\n")
        assertEquals("v0.3.1", pinnedVersion(root), "a val of the build file")
        writeText(join(root, "build.gradle.kts"), "val g = \"v0.4.0\"\nplugins {\n    id(\"io.github.caspianvahagn.gokotlin\") version \"\$g\"\n}\n")
        assertEquals("v0.4.0", pinnedVersion(root), "an interpolated val")
        writeText(join(root, "build.gradle.kts"), "plugins {\n    id(\"io.github.caspianvahagn.gokotlin\")\n        version \"\${goktVersion}\"\n}\n")
        writeText(join(root, "gradle.properties"), "org.gradle.jvmargs=-Xmx2g\ngoktVersion=0.5.0\n")
        assertEquals("v0.5.0", pinnedVersion(root), "a gradle.properties entry, the line wrapped")
        writeText(join(root, "build.gradle.kts"), "plugins { alias(libs.plugins.gokotlin) }\n")
        mkdirAll(join(root, "gradle"), ModePerm)
        writeText(join(root, "gradle", "libs.versions.toml"), "[versions]\ngokt = \"0.6.0\"\n\n[plugins]\ngokotlin = { id = \"io.github.caspianvahagn.gokotlin\", version.ref = \"gokt\" }\n")
        assertEquals("v0.6.0", pinnedVersion(root), "a version catalog entry with version.ref")
        writeText(join(root, "gradle", "libs.versions.toml"), "[plugins]\ngokotlin = { id = \"io.github.caspianvahagn.gokotlin\", version = \"0.7.0\" }\n")
        assertEquals("v0.7.0", pinnedVersion(root), "a version catalog entry with a version")
        writeText(join(root, "build.gradle.kts"), "")
        writeText(join(root, "settings.gradle.kts"), "pluginManagement { plugins { id(\"io.github.caspianvahagn.gokotlin\") version \"0.8.0\" } }\n")
        assertEquals("v0.8.0", pinnedVersion(root), "settings.gradle.kts")
    }

    @Test
    fun `a downloaded JDK is outdated when Adoptium serves another archive, and never when it cannot be asked (P-132, Q353)`() {
        val old = "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.4%2B7/OpenJDK25U-jdk_x64_linux_hotspot_25.0.4_7.tar.gz"
        val current = "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5%2B8/OpenJDK25U-jdk_x64_linux_hotspot_25.0.5_8.tar.gz"
        assertTrue(jdkOutdated(old, current))
        assertFalse(jdkOutdated(current, current))
        assertFalse(jdkOutdated(old, null), "offline")
        assertFalse(jdkOutdated(null, current), "no downloaded JDK")
        assertEquals("OpenJDK25U-jdk_x64_linux_hotspot_25.0.5_8.tar.gz", jdkArchiveName(current))
        assertTrue(offlineHint("dial tcp: lookup proxy.golang.org: no such host").contains("gokt setup"))
        assertEquals("", offlineHint("module not found"))
    }

    @Test
    fun `a fresh release the checksum database does not know yet gets its own hint (P-306, GK-114)`() {
        val recorded = """go: github.com/CaspianVahagn/gokotlin/bind@v0.8.0-alpha: verifying module: github.com/CaspianVahagn/gokotlin/bind@v0.8.0-alpha: reading https://sum.golang.org/lookup/github.com/!caspian!vahagn/gokotlin/bind@v0.8.0-alpha: 404 Not Found
\tserver response:
\tnot found: github.com/CaspianVahagn/gokotlin@v0.8.0-alpha: invalid version: unknown revision v0.8.0-alpha"""
        assertTrue(releaseNotIndexed(recorded))
        assertTrue(indexHint(recorded).contains("GONOSUMDB=github.com/CaspianVahagn/gokotlin GOPROXY=direct"))
        assertFalse(releaseNotIndexed("go: github.com/other/mod@v1.0.0: verifying module: 404 Not Found"), "another module")
        assertFalse(releaseNotIndexed("dial tcp: lookup proxy.golang.org: no such host"), "a missing network is the other hint")
        assertEquals("", indexHint("module not found"))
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
