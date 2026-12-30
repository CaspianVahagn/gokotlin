import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P-493: the `rt` of `go.mod` against the compiler's version. The messages are the ones the CLI test (RtVersionTest) and the Gradle plugin test expect. */
class RtCheckTest : TempDirTest() {
    private val compiler = "v0.19.0-alpha"
    private val module = "module example.com/demo\n\ngo 1.26\n"

    private fun project(goMod: String): String {
        val dir = tempDir()
        writeText(join(dir, "go.mod"), module + goMod)
        return dir
    }

    @Test
    fun `an older rt is an error with both versions and the go get command`() {
        val m = compareRt("v0.17.0-alpha", compiler)!!
        assertTrue(m.older)
        assertEquals("go.mod requires $RT_MODULE v0.17.0-alpha, older than this compiler (gokt v0.19.0-alpha): run `go get $RT_MODULE@v0.19.0-alpha`", m.message)
        assertFalse(checkRtVersion(project("require $RT_MODULE v0.17.0-alpha\n"), compiler, "off"))
    }

    @Test
    fun `a newer rt is a warning, the same one is nothing`() {
        val m = compareRt("v0.20.0", compiler)!!
        assertFalse(m.older)
        assertEquals("go.mod requires $RT_MODULE v0.20.0, newer than this compiler (gokt v0.19.0-alpha): update gokt, or run `go get $RT_MODULE@v0.19.0-alpha`", m.message)
        assertTrue(checkRtVersion(project("require $RT_MODULE v0.20.0\n"), compiler, "off"))
        assertNull(compareRt(compiler, compiler))
        assertTrue(checkRtVersion(project("require (\n\t$RT_MODULE v0.19.0-alpha // indirect\n)\n"), compiler, "off"))
    }

    @Test
    fun `a replace, in a line or a block, and a go_mod without rt are not checked`() {
        assertTrue(checkRtVersion(project("require $RT_MODULE v0.0.0\n\nreplace $RT_MODULE => ../rt\n"), compiler, "off"))
        assertTrue(checkRtVersion(project("require $RT_MODULE v0.0.0\n\nreplace (\n\t$RT_MODULE => ../rt\n)\n"), compiler, "off"))
        assertTrue(checkRtVersion(project(""), compiler, "off"))
        assertEquals("v0.1.0", readRtRequire("require (\n\t$RT_MODULE v0.1.0\n)\nexclude (\n\t$RT_MODULE v0.0.1\n)\n").version)
    }

    @Test
    fun `a go_work that has rt is not checked, unless GOWORK is off`() {
        val root = tempDir()
        writeText(join(root, "rt", "go.mod"), "module $RT_MODULE\n\ngo 1.26\n")
        writeText(join(root, "app", "go.mod"), module + "require $RT_MODULE v0.1.0\n")
        writeText(join(root, "go.work"), "go 1.26\n\nuse (\n\t./app\n\t./rt\n)\n")
        val app = join(root, "app")
        assertTrue(checkRtVersion(app, compiler, ""))
        assertFalse(checkRtVersion(app, compiler, "off"))
        writeText(join(root, "go.work"), "go 1.26\n\nuse ./app\n")
        assertFalse(checkRtVersion(app, compiler, ""))
        writeText(join(root, "go.work"), "go 1.26\n\nuse ./app\n\nreplace $RT_MODULE => ./rt\n")
        assertTrue(checkRtVersion(app, compiler, ""))
    }

    @Test
    fun `a require of rt that go mod tidy removed is written again once the generated Go imports it`() {
        val root = project("")
        val generated = join(root, "gen", "cmd", "demo", "Main.go")
        writeText(generated, "package main\n\nimport \"fmt\"\n")
        restoreRtRequire(root, compiler, "off")
        assertNull(readRtRequire(readText(join(root, "go.mod"))).version)
        writeText(generated, "package main\n\nimport \"$RT_MODULE\"\n")
        restoreRtRequire(root, compiler, "off")
        assertEquals(compiler, readRtRequire(readText(join(root, "go.mod"))).version)
    }

    @Test
    fun `the require of rt is not added where a go_work has rt`() {
        val root = tempDir()
        writeText(join(root, "rt", "go.mod"), "module $RT_MODULE\n\ngo 1.26\n")
        writeText(join(root, "app", "go.mod"), module)
        writeText(join(root, "app", "gen", "a.go"), "import \"$RT_MODULE\"\n")
        writeText(join(root, "go.work"), "go 1.26\n\nuse (\n\t./app\n\t./rt\n)\n")
        restoreRtRequire(join(root, "app"), compiler, "")
        assertEquals(module, readText(join(root, "app", "go.mod")))
    }
}
