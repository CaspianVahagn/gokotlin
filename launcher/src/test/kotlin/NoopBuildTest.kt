import go.os.symlink
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The pieces of the native no-op build (P-251) that the cross-check test (cli/.../NativeDigestTest.kt) does not single out: the options it decides on, the files java.nio
 * sees, the `replace` targets and the go.work warning. The digest itself is compared with the JVM's there.
 */
class NoopBuildTest : TempDirTest() {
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
    fun `--prod and --pgo are options of the build and part of its digest (P-379 phase 2)`() {
        val none = parseBuildFlags(emptyList())!!
        assertEquals(false, none.prod)
        assertNull(none.pgo)
        val prod = parseBuildFlags(listOf("--prod", "--pgo=cpu.pgo", "--pgo", "other.pgo"))!!
        assertTrue(prod.prod)
        assertEquals("other.pgo", prod.pgo, "the last one wins")
        assertEquals("off", parseBuildFlags(listOf("--pgo=off"))!!.pgo)
        for (bad in listOf(listOf("--prod=1"), listOf("--pgo"), listOf("--pgo="), listOf("--pgo", "--prod"))) assertNull(parseBuildFlags(bad), "$bad")

        val d = tempDir()
        val a = join(d, "a.pgo")
        val b = join(d, "b.pgo")
        writeText(a, "profile a")
        writeText(b, "profile b")
        assertEquals("mode=dev pgo=none", prodDigestPart(false, null))
        assertEquals("mode=prod pgo=none devirtualize=off", prodDigestPart(true, null))
        assertEquals("mode=prod pgo=${sha256Text("profile a")} devirtualize=off", prodDigestPart(true, a))
        assertTrue(prodDigestPart(true, a) != prodDigestPart(true, b), "a changed profile is another build")
        assertTrue(prodDigestPart(true, a) != prodDigestPart(false, a), "the mode is part of the digest")
        // P-401: the closed world of `--prod` (prod.devirtualize) is part of the digest of a prod build; a dev build has none
        assertEquals("mode=prod pgo=none devirtualize=on", prodDigestPart(true, null, true))
        assertTrue(prodDigestPart(true, null, true) != prodDigestPart(true, null, false), "prod.devirtualize is another build")
        assertEquals("mode=dev pgo=none", prodDigestPart(false, null, false))
        assertTrue(devirtualizes(true, false, GoktYaml()), "on by default")
        assertFalse(devirtualizes(true, false, GoktYaml(prodDevirtualize = false)), "prod.devirtualize: false")
        assertFalse(devirtualizes(false, false, GoktYaml()), "a dev build")
        assertFalse(devirtualizes(true, true, GoktYaml()), "an export check is never closed")
        writeText(a, "profile a2")
        assertEquals("mode=prod pgo=${sha256Text("profile a2")} devirtualize=off", prodDigestPart(true, a), "the bytes, not the name")
    }

    @Test
    fun `the profile of a build is --pgo, else prod_pgo of a prod build, and a missing file is an error with its place`() {
        val d = tempDir()
        writeText(join(d, "profiles", "cpu.pgo"), "x")
        writeText(join(d, "other.pgo"), "y")
        fun project(yaml: String): ResolvedProject = ResolvedProject(d, "m", GoktYaml.parse(yaml), emptyList(), emptyList(), emptyList(), emptyList())
        val withKey = project("prod:\n  pgo: profiles/cpu.pgo\n")
        assertEquals(join(d, "profiles", "cpu.pgo"), resolveProfile(true, null, withKey, d))
        assertNull(resolveProfile(false, null, withKey, d), "prod.pgo is the profile of --prod only")
        assertNull(resolveProfile(true, "off", withKey, d), "--pgo=off beats prod.pgo")
        assertEquals(join(d, "other.pgo"), resolveProfile(false, "other.pgo", withKey, d), "--pgo works without --prod")
        assertEquals(join(d, "other.pgo"), resolveProfile(true, join(d, "other.pgo"), withKey, d), "--pgo beats prod.pgo, absolute or relative to the working directory")
        assertNull(resolveProfile(true, null, project(""), d), "--prod without a profile")
        val missing = project("source: src\nprod:\n  pgo: nope.pgo\n")
        val e = assertFailsWith<GoktException> { resolveProfile(true, null, missing, d) }
        assertTrue(e.message!!.startsWith("gokt.yaml:3: prod.pgo: no profile file 'nope.pgo'"), e.message)
        assertNull(resolveProfile(false, null, missing, d), "a dev build does not read prod.pgo")
        assertTrue(assertFailsWith<GoktException> { resolveProfile(false, "nope.pgo", withKey, d) }.message!!.startsWith("--pgo: no profile file 'nope.pgo'"))
    }

    @Test
    fun `applyProfile copies the profile to every gen_cmd directory and a build without one removes it again`() {
        val d = tempDir()
        val profile = join(d, "cpu.pgo")
        writeText(profile, "profile")
        writeText(join(d, "gen", "cmd", "app", "main.go"), "package main")
        writeText(join(d, "gen", "cmd", "tool", "main.go"), "package main")
        writeText(join(d, "gen", "lib", "lib.go"), "package lib")
        val project = ResolvedProject(d, "m", GoktYaml(), emptyList(), emptyList(), emptyList(), emptyList())
        val before = treeDigest(join(d, "gen"))
        applyProfile(project, profile)
        assertEquals("profile", readText(join(d, "gen", "cmd", "app", "default.pgo")))
        assertEquals("profile", readText(join(d, "gen", "cmd", "tool", "default.pgo")), "one profile per project, shared by every main package")
        assertTrue(!exists(join(d, "gen", "lib", "default.pgo")))
        val after = treeDigest(join(d, "gen"))
        assertTrue(before != after)
        writeText(profile, "profile 2")
        applyProfile(project, profile)
        assertEquals("profile 2", readText(join(d, "gen", "cmd", "app", "default.pgo")))
        applyProfile(project, null)
        assertTrue(!exists(join(d, "gen", "cmd", "app", "default.pgo")) && !exists(join(d, "gen", "cmd", "tool", "default.pgo")))
        assertEquals(before, treeDigest(join(d, "gen")), "gen/ is what it was: deterministic per mode and profile")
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
