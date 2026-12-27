package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * P-682 (ADR-0067): `gokt bind --out <dir>` writes the stubs, the stdlib sources, `dependencies.txt` and `sources.txt` to a directory outside the project and nothing into the
 * project, whatever the binding needs of `go.mod` and `go.sum`. Plain Go modules come from a file:// proxy with a module cache of its own: no network.
 */
class BindOutTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val bindDir = repo.resolve("bind")

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); return Files.writeString(file, text) }

    /** Publishes the plain Go module [module]@v1.0.0 on the proxy [dir]. */
    private fun publish(dir: Path, module: String, require: String?, go: String) {
        val v = Files.createDirectories(dir.resolve(module).resolve("@v"))
        val mod = "module $module\n\ngo 1.26\n" + if (require == null) "" else "\nrequire $require v1.0.0\n"
        write(v.resolve("v1.0.0.info"), "{\"Version\":\"v1.0.0\",\"Time\":\"2024-01-01T00:00:00Z\"}")
        write(v.resolve("v1.0.0.mod"), mod)
        write(v.resolve("list"), "v1.0.0\n")
        ZipOutputStream(Files.newOutputStream(v.resolve("v1.0.0.zip"))).use { zip ->
            for ((p, t) in mapOf("go.mod" to mod, "m.go" to go)) { zip.putNextEntry(ZipEntry("$module@v1.0.0/$p")); zip.write(t.toByteArray()); zip.closeEntry() }
        }
    }

    private class Fixture(val app: Path, val lib: Path, val env: Map<String, String>)

    /**
     * `app` with a `path:` library `../lib` that imports `example.com/mid` (which needs `example.com/leaf`), a relative `replace` (`../local`), a test and a fixture; its `go.mod`
     * requires neither mid nor leaf and there is no `go.sum`, so a plain `gokt bind` would write both.
     */
    private fun fixture(tmp: Path): Fixture {
        val proxy = tmp.resolve("proxy")
        publish(proxy, "example.com/leaf", null, "package leaf\n\ntype Text struct{ S string }\n")
        publish(proxy, "example.com/mid", "example.com/leaf", "package mid\n\nimport \"example.com/leaf\"\n\nfunc Shout(s string) leaf.Text { return leaf.Text{S: s} }\n")
        val lib = tmp.resolve("lib")
        write(lib.resolve("go.mod"), "module example.com/loud\n\ngo 1.26\n\nrequire (\n\texample.com/mid v1.0.0\n\texample.com/leaf v1.0.0 // indirect\n)\n")
        write(lib.resolve("kt/loud/Loud.kt"), "package loud\n\nimport go.example.com.mid.shout\n\nfun loud(s: String): String = shout(s).s\n")
        write(lib.resolve("gokt.yaml"), "source: kt\n")
        write(tmp.resolve("local/go.mod"), "module example.com/local\n\ngo 1.26\n")
        write(tmp.resolve("local/l.go"), "package local\n\nfunc Here() string { return \"here\" }\n")
        val app = tmp.resolve("app")
        write(app.resolve("go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire example.com/local v0.0.0\n\nreplace example.com/local => ../local\n")
        write(app.resolve("gokt.yaml"), "dependencies:\n  - path: ../lib\n")
        write(app.resolve("src/main/kotlin/Main.kt"), "import go.example.com.local.here\nimport gokotlin.concurrent.group\nimport loud.loud\n\nfun main() {\n    println(loud(here()))\n}\n")
        write(app.resolve("src/test/kotlin/MainTest.kt"), "import go.strings.toUpper\n\nfun upper(s: String): String = toUpper(s)\n")
        write(app.resolve("src/testFixtures/kotlin/Fix.kt"), "fun fix(): Int = 1\n")
        val binder = tmp.resolve("gokt-bind").toString()
        val built = TestBuild.exec(bindDir, System.getenv(), "go", "build", "-o", binder, ".")
        assertEquals(0, built.first, built.second)
        val env = System.getenv() + mapOf(
            "GOPROXY" to proxy.toUri().toString().trimEnd('/'), "GOMODCACHE" to tmp.resolve("modcache").toString(), "GOSUMDB" to "off", "GONOSUMDB" to "*", "GOFLAGS" to "-modcacherw",
            "GOTOOLCHAIN" to "local", "GOKT_BIND" to binder,
        )
        return Fixture(app, lib, env)
    }

    /** Every file and directory of the project directories, with its bytes and its time. */
    private fun state(vararg dirs: Path): Map<String, String> = dirs.flatMap { d -> Files.walk(d).use { it.toList() } }.associate { f ->
        f.toString() to (if (Files.isRegularFile(f)) Files.readString(f) else "dir") + " " + Files.getLastModifiedTime(f)
    }

    private fun files(dir: Path): Map<String, String> =
        Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associate { dir.relativize(it).toString().replace('\\', '/') to Files.readString(it) }.toSortedMap()

    private fun bind(f: Fixture, out: Path, env: Map<String, String> = f.env, vararg more: String): Triple<Int, String, String> =
        TestBuild.gokt(f.app, "bind", "--out", out.toString(), *more, bindDir = bindDir, env = env)

    @Test
    fun `P-682 the output has what the IDE reads, the project stays as it is, the message names what go_sum lacks`(@TempDir tmp: Path) {
        val f = fixture(tmp.toRealPath())
        val before = state(f.app, f.lib)
        val out = tmp.toRealPath().resolve("the output") // a space: the path goes to go in GOFLAGS
        val (code, stdout, err) = bind(f, out)
        assertEquals(0, code, err)
        assertEquals(before, state(f.app, f.lib), "nothing in the project or its library changes")
        assertEquals("$out/bindings\n", stdout)
        assertEquals(
            "gokt: go.mod lacks 2 requirements and go.sum lacks 4 checksums that the bindings need: added to the copies in $out/module, the project is not changed " +
                "(gokt build in ${f.app} adds them there)\n", err,
        )
        assertEquals("main\t${f.app}/src/main/kotlin\nfixtures\t${f.app}/src/testFixtures/kotlin\ntest\t${f.app}/src/test/kotlin\n", Files.readString(out.resolve("sources.txt")))
        assertEquals("${f.lib}/kt\n", Files.readString(out.resolve("dependencies.txt")))
        assertEquals(files(repo.resolve("stdlib/src")), files(out.resolve("stdlib")))

        // the same stubs as without the flag, which does write into the project
        val outside = files(out.resolve("bindings"))
        for (stub in listOf("go/example.com/mid.kt", "go/example.com/leaf.kt", "go/example.com/local.kt", "go/strings.kt")) assertTrue(stub in outside, "$stub in ${outside.keys}")
        assertTrue(outside.keys.any { it.startsWith("gokotlin-ext/concurrent/") }, outside.keys.toString())
        val plain = TestBuild.gokt(f.app, "bind", bindDir = bindDir, env = f.env)
        assertEquals(0, plain.first, plain.third)
        assertEquals("${f.app}/build/gokt/bindings\n", plain.second)
        assertEquals(files(f.app.resolve("build/gokt/bindings")), outside)
        assertTrue(Files.readString(f.app.resolve("go.mod")).contains("example.com/mid v1.0.0"), "the control: the plain command completes go.mod")

        // the project is complete now: no message any more
        val complete = bind(f, out)
        assertEquals(0, complete.first, complete.third)
        assertEquals("", complete.third)
    }

    @Test
    fun `P-682 an unchanged second run writes nothing and needs no proxy, a changed library drops what it no longer needs`(@TempDir tmp: Path) {
        val f = fixture(tmp.toRealPath())
        val out = tmp.toRealPath().resolve("out")
        assertEquals(0, bind(f, out).first)
        val module = files(out.resolve("module"))
        fun written() = state(out.resolve("bindings"), out.resolve("stdlib"), out.resolve("module"), out.resolve("sources.txt"), out.resolve("dependencies.txt"))
        val before = written()
        val again = bind(f, out, f.env + ("GOPROXY" to "off"))
        assertEquals(0, again.first, again.third)
        assertEquals(before, written(), "the IDE does not index an unchanged file again")
        assertTrue(module.getValue("go.mod").contains("example.com/mid v1.0.0"))

        // stale files of an older toolchain go, a removed library takes its requirements along
        write(out.resolve("stdlib/kotlin/Gone.kt"), "package kotlin\n")
        write(f.app.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(f.app.resolve("src/main/kotlin/Main.kt"), "import go.example.com.local.here\n\nfun main() {\n    println(here())\n}\n")
        val less = bind(f, out)
        assertEquals(0, less.first, less.third)
        assertEquals("", less.third)
        assertEquals(Files.readString(f.app.resolve("go.mod")), Files.readString(out.resolve("module/go.mod")))
        assertFalse(Files.exists(out.resolve("dependencies.txt")))
        assertFalse(Files.exists(out.resolve("stdlib/kotlin/Gone.kt")))
        assertEquals(emptyList<String>(), files(out.resolve("bindings")).keys.filter { "mid" in it || "gokotlin-ext" in it })
    }

    @Test
    fun `P-682 a failure and a refused directory write nothing into the project, a directory of the user is not touched`(@TempDir tmp: Path) {
        val f = fixture(tmp.toRealPath())
        val before = state(f.app, f.lib)
        val root = tmp.toRealPath()
        // offline with an empty module cache
        val offline = bind(f, root.resolve("out"), f.env + ("GOPROXY" to "off"))
        assertEquals(1, offline.first)
        assertTrue(offline.third.startsWith("gokt: go.mod and go.sum are incomplete for the dependencies: go mod download failed:"), offline.third)
        assertFalse(Files.exists(root.resolve("out/sources.txt")), "no sources.txt before a run succeeded")

        val link = Files.createSymbolicLink(root.resolve("link"), f.app)
        for (inside in listOf(f.app, f.app.resolve("build/x"), link.resolve("y"), root)) {
            val (code, _, err) = bind(f, inside)
            assertEquals(2, code, err)
            assertTrue(err.startsWith("gokt: --out $inside must be a directory outside the project ${f.app}"), err)
        }
        val mine = root.resolve("mine")
        write(mine.resolve("stdlib/My.kt"), "mine")
        val foreign = bind(f, mine)
        assertEquals(1, foreign.first)
        assertEquals("gokt: --out $mine is not empty and was not written by gokt bind --out: name a new or an empty directory\n", foreign.third)
        assertEquals(mapOf("stdlib/My.kt" to "mine"), files(mine))
        val both = bind(f, root.resolve("out"), f.env, "--sources", "x")
        assertEquals(2, both.first)
        assertTrue(both.third.startsWith("gokt: gokt bind --out is for a project"), both.third)
        assertEquals(before, state(f.app, f.lib))
    }
}
