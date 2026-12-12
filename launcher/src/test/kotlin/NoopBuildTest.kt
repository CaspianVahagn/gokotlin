import go.os.symlink
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The pieces of the native no-op build (P-251) that the cross-check test (cli/.../NativeDigestTest.kt) does not single out: the options it decides on, the files java.nio
 * sees, the `replace` targets and the go.work warning. The digest itself is compared with the JVM's there.
 */
class NoopBuildTest {
    @Test
    fun `the options of gokt build as the JVM CLI reads them, anything else is the JVM's`() {
        val none = parseBuildFlags(emptyList())!!
        assertEquals(false, none.debug)
        assertNull(none.tags)
        assertNull(none.bindTransitive)
        val all = parseBuildFlags(listOf("--tests", "--export-check", "--tags", "b, a", "--bind-transitive=0", "--tags=c"))!!
        assertTrue(all.tests && all.exportCheck && !all.noCache)
        assertEquals(listOf("c"), all.tags, "the last one wins")
        assertEquals(false, all.bindTransitive)
        assertEquals(listOf("b", "a"), parseBuildFlags(listOf("--tags", "b, a"))!!.tags, "sorted later, with the other sources")
        assertEquals(emptyList<String>(), parseBuildFlags(listOf("--tags="))!!.tags, "an empty flag still wins over GOKT_TAGS and gokt.yaml")
        assertTrue(parseBuildFlags(listOf("--no-cache"))!!.noCache)
        assertTrue(parseBuildFlags(listOf("--debug"))!!.debug)
        for (bad in listOf(listOf("--frob"), listOf("x"), listOf("--"), listOf("--debug=1"), listOf("--tags"), listOf("--tags", "--debug"), listOf("--bind-transitive=2"),
            listOf("--tags=a-b"), listOf("--tags=ä"), listOf("--listen", "x"))) {
            assertNull(parseBuildFlags(bad), "$bad")
        }
    }

    @Test
    fun `files as Files_walk and isRegularFile see them, symbolic links included`() {
        val d = tempDir()
        writeText(join(d, "src", "a.kt"), "a")
        writeText(join(d, "src", "sub", "b.kt"), "b")
        writeText(join(d, "outside", "c.kt"), "c")
        symlink(join(d, "outside", "c.kt"), join(d, "src", "link.kt"))
        symlink(join(d, "outside"), join(d, "src", "dirlink"))
        symlink(join(d, "nowhere.kt"), join(d, "src", "broken.kt"))
        symlink(join(d, "src"), join(d, "srclink"))
        val found = kotlinFilesBelow(join(d, "src")).map { relSlash(d, it) }
        assertEquals(listOf("src/a.kt", "src/link.kt", "src/sub/b.kt"), found, "a link to a file counts, a link to a directory is not entered, a broken one is nothing")
        assertEquals(emptyList<String>(), kotlinFilesBelow(join(d, "srclink")), "a start that is a link yields the link only")
        assertEquals("absent", treeDigest(join(d, "missing")))
        assertEquals(treeDigest(join(d, "outside")), treeDigest(join(d, "outside")))
        assertEquals(sha256Text(""), treeDigest(join(d, "srclink")), "a linked directory: no files")
    }

    @Test
    fun `the local replace targets of go_mod`() {
        val d = tempDir()
        writeText(join(d, "go.mod"), "module x\n\nreplace a => ../a // c\nreplace (\n\tb v1 => ./b\n\tc => example.com/c v1.0.0\n\t\"q\" => \"/abs/q\"\n)\nreplace\td => ..\nreplace e => ./b\n")
        assertEquals(listOf("..", "../a", "./b", "/abs/q"), localReplaceTargets(d))
        assertEquals(emptyList<String>(), localReplaceTargets(tempDir()))
    }

    @Test
    fun `the go_work warning of a project that the workspace does not use`() {
        val ws = tempDir()
        writeText(join(ws, "go.work"), "go 1.26\n\nuse (\n\t./lib // the library\n\t\"./other\"\n)\nuse ./x\n")
        val app = join(ws, "app")
        ensureDir(app)
        ensureDir(join(ws, "lib"))
        assertEquals(listOf("./lib", "./other", "./x"), goWorkUseDirs(readText(join(ws, "go.work"))))
        val hint = goWorkHint(app, "")
        assertNotNull(hint)
        assertTrue(hint.startsWith("warning: ${join(ws, "go.work")} does not use this project"), hint)
        assertTrue(hint.contains("add the line `use ./app` to it"), hint)
        assertNull(goWorkHint(join(ws, "lib"), ""), "used")
        assertNull(goWorkHint(app, "off"))
        assertNull(goWorkHint(app, join(ws, "missing.work")))
        assertEquals(hint, goWorkHint(app, "auto"))
        assertEquals(hint, goWorkHint(app, join(ws, "go.work")))
    }
}
