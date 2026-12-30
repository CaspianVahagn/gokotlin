import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P-682: `gokt bind --out` without the Go commands: the refused directories, the copies of go.mod and go.sum, GOFLAGS, sources.txt (cli's BindOutTest runs the command itself). */
class BindOutTest : TempDirTest() {
    @Test
    fun `GOFLAGS name the copy and keep the flags of the user`() {
        assertEquals("-mod=mod -modfile=/o/go.mod", modFileGoFlags("", "/o/go.mod"))
        assertEquals("-tags=x -mod=mod '-modfile=/my out/go.mod'", modFileGoFlags("-tags=x", "/my out/go.mod"))
        assertEquals("-mod=mod \"-modfile=/it's a dir/go.mod\"", modFileGoFlags("", "/it's a dir/go.mod"))
        assertFailsWith<GoktException> { modFileGoFlags("", "/a ' and \"/go.mod") }
    }

    @Test
    fun `directories in, around and not of ours are refused`() {
        val d = tempDir()
        val root = join(d, "p")
        writeText(join(root, "go.mod"), "module example.com/p\n\ngo 1.26\n")
        for (out in listOf(root, join(root, "build", "x"), d)) assertEquals(2, assertFailsWith<GoktException> { openBindOut(root, out) }.exitCode, out)
        val mine = join(d, "mine")
        writeText(join(mine, "letter.txt"), "x")
        assertEquals(1, assertFailsWith<GoktException> { openBindOut(root, mine) }.exitCode)
        val out = join(d, "new", "out")
        assertTrue(isRegularFile(join(openBindOut(root, out).dir, BIND_OUT_MARK)))
        openBindOut(root, out) // our mark: taken again
    }

    @Test
    fun `the copies keep what was added until the project changes`() {
        val d = tempDir()
        val root = join(d, "p")
        val mod = "module example.com/p\n\ngo 1.26\n"
        writeText(join(root, "go.mod"), mod)
        fun opened(): ModuleCopy = ModuleCopy(root, join(d, "copy")).also { it.open(); it.settle(emptyList()) }
        val first = opened()
        assertEquals(mod, readText(first.goMod))
        assertNull(first.lacking())
        writeText(first.goMod, "$mod\nrequire example.com/x v1.0.0\n")
        writeText(join(d, "copy", "go.sum"), "example.com/x v1.0.0 h1:a\nexample.com/x v1.0.0/go.mod h1:b\n")
        val lacking = opened().lacking() ?: ""
        assertTrue(lacking.startsWith("go.mod lacks 1 requirement and go.sum lacks 2 checksums"), lacking)
        writeText(join(root, "go.mod"), "$mod\n// changed\n")
        val again = opened()
        assertEquals("$mod\n// changed\n", readText(again.goMod))
        assertNull(again.lacking())
    }
}
