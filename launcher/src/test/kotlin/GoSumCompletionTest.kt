import go.os.getenv
import go.os.remove
import go.os.setenv
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** P-264 (GK-099): `go.sum` complete for a plain `go build` also in a project without libraries. */
class GoSumCompletionTest {
    private fun scaffold(version: String): String {
        val dir = join(tempDir(), "demo")
        assertEquals(0, runInit(InitOptions(dir, "example.com/demo", null, false, null, version, false)))
        // what the compile writes: a package of gen/ that imports rt
        writeText(join(dir, "gen", "cmd", "demo", "main.go"), "package main\n\nimport _ \"github.com/CaspianVahagn/gokotlin/rt\"\n\nfunc main() {}\n")
        return dir
    }

    @Test
    fun `the trigger is a missing module hash of a direct requirement, replaced and indirect modules do not count`() {
        val d = tempDir()
        writeText(join(d, "go.mod"), "module x\n\ngo 1.26\n\nrequire (\n\ta.example/a v1.0.0\n\tb.example/b v1.0.0 // indirect\n\tc.example/c v1.0.0\n)\n\nreplace c.example/c => ../c\n")
        assertTrue(goSumLacksModules(d), "no go.sum")
        writeText(join(d, "go.sum"), "a.example/a v1.0.0/go.mod h1:abc=\n")
        assertTrue(goSumLacksModules(d), "only the go.mod line")
        writeText(join(d, "go.sum"), "a.example/a v1.0.0/go.mod h1:abc=\na.example/a v1.0.0 h1:def=\n")
        assertFalse(goSumLacksModules(d))
        writeText(join(d, "go.mod"), "module x\n\ngo 1.26\n")
        remove(join(d, "go.sum"))
        assertFalse(goSumLacksModules(d), "no requirements")
        assertFalse(goSumLacksModules(join(d, "none")), "no go.mod")
    }

    @Test
    fun `go_sum without rt is completed and then a plain go build works`() {
        val dir = scaffold("v0.7.0-alpha")
        val proxy = getenv("GOPROXY")
        setenv("GOPROXY", "off")
        try {
            if (exists(join(dir, "go.sum"))) remove(join(dir, "go.sum"))
            assertTrue(goSumLacksModules(dir))
            assertEquals(null, completeGoMod(dir, false, emptyList()))
            assertFalse(goSumLacksModules(dir), readText(join(dir, "go.sum")))
            val r = runGo(dir, listOf("build", "-mod=readonly", "./gen/cmd/demo"))
            assertEquals(0, r.first, r.second)
        } finally {
            setenv("GOPROXY", proxy)
        }
    }
}
