import go.io.fs.FileMode
import go.os.mkdirAll
import go.os.statResult
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InitCleanTest {
    private fun opts(dir: String, module: String? = "example.com/demo", name: String? = null, force: Boolean = false, localRt: String? = null) =
        InitOptions(dir, module, name, force, localRt, "v1.2.3", false)

    @Test
    fun `init writes the 15 files of the scaffold`() {
        val dir = join(tempDir(), "demo")
        assertEquals(0, runInit(opts(dir)))
        assertEquals("module example.com/demo\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n", readText(join(dir, "go.mod")))
        assertTrue(readText(join(dir, "build.gradle.kts")).contains("version \"v1.2.3\""))
        assertTrue(readText(join(dir, "settings.gradle.kts")).contains("rootProject.name = \"demo\""))
        assertTrue(readText(join(dir, "gokt.yaml")).contains("source: src/main/kotlin"))
        // P-168 (GK-037): `program:` and `dependencies:` are in the template, commented out with an example
        assertTrue(readText(join(dir, "gokt.yaml")).let { it.contains("# program: genki") && it.contains("# dependencies:") && it.contains("#   - path: ../lib") })
        assertTrue(isFile(join(dir, "src", "main", "kotlin", "Main.kt")))
        assertTrue(isFile(join(dir, "gradle", "wrapper", "gradle-wrapper.jar")))
        assertTrue(isFile(join(dir, ".run", "goktRun.run.xml")))
        assertEquals(15, countFiles(dir))
    }

    @Test
    fun `init writes gradlew with mode 0755 whatever the umask`() {
        // the mode is set after the write (chmod), so the umask of the process does not take bits off it
        val dir = join(tempDir(), "demo")
        assertEquals(0, runInit(opts(dir)))
        val info = statResult(join(dir, "gradlew")).getOrNull()!!
        assertTrue(info.mode().perm() == FileMode(493)) // 0755 (P-78: a named Go int compares with ==)
    }

    private fun countFiles(dir: String): Int {
        var n = 0
        for (name in listNames(dir)) {
            val p = join(dir, name)
            n += if (isDirectory(p)) countFiles(p) else 1
        }
        return n
    }

    @Test
    fun `init refuses a directory that is not empty unless forced`() {
        val dir = tempDir()
        writeText(join(dir, "x.txt"), "x")
        assertEquals(1, runInit(opts(dir)))
        assertFalse(exists(join(dir, "go.mod")))
        assertEquals(0, runInit(opts(dir, force = true)))
        assertTrue(exists(join(dir, "go.mod")))
    }

    @Test
    fun `init rejects a bad name and module with exit 2`() {
        assertEquals(2, runInit(opts(join(tempDir(), "a"), name = "bad\"name")))
        assertEquals(2, runInit(opts(join(tempDir(), "b"), module = "has space")))
        assertEquals(2, runInit(opts(join(tempDir(), "c"), localRt = tempDir())), "--local-rt must be an rt/ directory")
    }

    @Test
    fun `init derives the module from the directory name`() {
        val dir = join(tempDir(), "My App_1")
        assertEquals(0, runInit(opts(dir, module = null)))
        assertTrue(readText(join(dir, "go.mod")).startsWith("module example.com/my-app_1\n"), readText(join(dir, "go.mod")))
    }

    @Test
    fun `the init command line is parsed like the JVM one`() {
        val o = parseInit(listOf("demo", "--module", "m/x", "--gokt-version", "0.3.0", "--force", "--maven-local"))!!
        assertEquals("demo", o.dir)
        assertEquals("m/x", o.module)
        assertEquals("v0.3.0", o.version)
        assertTrue(o.force && o.mavenLocal)
        assertEquals(null, parseInit(listOf("--module")))
        assertEquals(null, parseInit(listOf("--nope")))
        assertEquals(null, parseInit(listOf("a", "b")))
    }

    private fun project(): String {
        val root = tempDir()
        writeText(join(root, "go.mod"), "module x\n")
        writeText(join(root, "src", "main", "kotlin", "Main.kt"), "fun main() {}\n")
        writeText(join(root, "gen", "cmd", "x", "Main.go"), "package main\n")
        writeText(join(root, "build", "gokt", "last-build"), "digest\n")
        writeText(join(root, "build", "gokt", "bin", "gokt-bind"), "binary")
        writeText(join(root, "build", "gokt", "cache", "k"), "cached")
        writeText(join(root, "build", "other.txt"), "stays")
        return root
    }

    @Test
    fun `clean removes gen and the work files but keeps gokt-bind and the cache`() {
        val root = project()
        assertEquals(0, clean(root, false))
        assertFalse(exists(join(root, "gen")))
        assertFalse(exists(join(root, "build", "gokt", "last-build")))
        assertTrue(exists(join(root, "build", "gokt", "bin", "gokt-bind")))
        assertTrue(exists(join(root, "build", "gokt", "cache", "k")))
        assertTrue(exists(join(root, "build", "other.txt")))
        assertTrue(exists(join(root, "src", "main", "kotlin", "Main.kt")) && exists(join(root, "go.mod")))
    }

    @Test
    fun `clean --all removes the binary and the cache too`() {
        val root = project()
        assertEquals(0, clean(root, true))
        assertFalse(exists(join(root, "build", "gokt")))
        assertTrue(exists(join(root, "build", "other.txt")))
        assertEquals(0, clean(root, true), "nothing to clean is not an error")
    }

    @Test
    fun `clean outside a project is exit 1`() {
        assertEquals(1, clean(join(tempDir(), "nowhere"), false).let { if (findProjectRoot(join(tempDir(), "nowhere")) == null) it else 1 })
    }
}
