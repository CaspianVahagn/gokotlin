package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-183 (GK-042): the projects of one workspace (`go.work` that lists them) bind a Go package once: one binding cache below the directory of the `go.work`, keyed by
 * the import closure of each package. Offline: the standard library and a Go module replaced by a local directory.
 */
class WorkspaceBindCacheTest {
    private val bindDir: Path = Path.of(System.getProperty("gokt.bindDir"))

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    private val env = System.getenv().filterKeys { it != "GOFLAGS" } + mapOf("GOKT_VERBOSE" to "1", "GOPROXY" to "off", "GOWORK" to "off")

    // ---- where the cache is

    @Test
    fun `the cache of a project listed in the nearest go_work is below that go_work, otherwise the project's own`(@TempDir tmp: Path) {
        val ws = tmp.resolve("ws")
        write(ws.resolve("go.work"), "go 1.26\n\n// gokt:projects begin\nuse ./core\nuse (\n\t./apps/one\n\t\"./apps/two\" // quoted\n)\n// gokt:projects end\n")
        for (p in listOf("core", "apps/one", "apps/two", "apps/three")) write(ws.resolve(p).resolve("go.mod"), "module example.com/x\n\ngo 1.26\n")
        assertEquals(ws.resolve("build/gokt/cache"), Gokt.bindCacheDir(ws.resolve("core")))
        assertEquals(ws.resolve("build/gokt/cache"), Gokt.bindCacheDir(ws.resolve("apps/one")))
        assertEquals(ws.resolve("build/gokt/cache"), Gokt.bindCacheDir(ws.resolve("apps/two")))
        assertEquals(ws.resolve("apps/three/build/gokt/cache"), Gokt.bindCacheDir(ws.resolve("apps/three")), "not listed: its own")
        assertEquals(tmp.resolve("alone/build/gokt/cache"), Gokt.bindCacheDir(tmp.resolve("alone")), "no go.work: its own")

        // the root project of a workspace (`use .`, genki) keeps its own directory, which is the one of the workspace
        write(tmp.resolve("root/go.work"), "go 1.26\n\nuse .\nuse ./app\n")
        assertEquals(tmp.resolve("root/build/gokt/cache"), Gokt.bindCacheDir(tmp.resolve("root")))
        assertEquals(tmp.resolve("root/build/gokt/cache"), Gokt.bindCacheDir(tmp.resolve("root/app")))

        // the nearest go.work decides, as for the Go tools
        write(ws.resolve("apps/go.work"), "go 1.26\n\nuse ./three\n")
        assertEquals(ws.resolve("apps/build/gokt/cache"), Gokt.bindCacheDir(ws.resolve("apps/three")))
        assertEquals(ws.resolve("apps/one/build/gokt/cache"), Gokt.bindCacheDir(ws.resolve("apps/one")), "the nearest go.work does not list it")
    }

    // ---- builds

    /** A workspace: Go module `example.com/godep` (local), library `lib` (uses `strings` and the module), apps `a1` / `a2` (`path: ../lib`), all in `go.work`. */
    private fun workspace(tmp: Path): Path {
        val ws = tmp.resolve("ws")
        write(ws.resolve("go.work"), "go 1.26\n\n// gokt:projects begin\nuse ./lib\nuse ./a1\nuse ./a2\n// gokt:projects end\n")
        write(ws.resolve("godep/go.mod"), "module example.com/godep\n\ngo 1.26\n")
        write(ws.resolve("godep/g/g.go"), "package g\n\n// Shout is the loud form of s.\nfunc Shout(s string) string { return s + \"!\" }\n")
        val requireDep = "\nrequire example.com/godep v0.0.0\n\nreplace example.com/godep => ../godep\n"
        write(ws.resolve("lib/go.mod"), "module example.com/lib\n\ngo 1.26\n$requireDep")
        write(ws.resolve("lib/src/main/kotlin/greet/Greet.kt"), "package greet\n\nimport go.strings.toUpper\nimport go.example.com.godep.g.shout\n\nfun hello(name: String): String = shout(toUpper(\"hello \") + name)\n")
        for (a in listOf("a1", "a2")) {
            write(ws.resolve("$a/go.mod"), "module example.com/$a\n\ngo 1.26\n$requireDep")
            write(ws.resolve("$a/gokt.yaml"), "dependencies:\n  - path: ../lib\n")
            write(ws.resolve("$a/src/main/kotlin/app/Main.kt"), "package app\n\nimport greet.hello\n\nfun main() {\n    println(hello(\"$a\"))\n}\n")
        }
        return ws
    }

    private fun cacheLines(log: Captured) = log.toString().lines().filter { it.startsWith("gokt: bind cache ") }.map { it.removePrefix("gokt: bind cache ") }.sorted()

    private fun tree(dir: Path): Map<String, String> =
        if (!Files.isDirectory(dir)) emptyMap()
        else Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.sorted().toList() }.associate { dir.relativize(it).toString().replace('\\', '/') to Files.readString(it) }

    private fun build(dir: Path, noCache: Boolean = false): Captured {
        val log = Captured()
        val outcome = Gokt.build(dir, log.stream, bindDir, noCache = noCache, env = env)
        assertEquals(0, outcome.exitCode, log.toString())
        return log
    }

    @Test
    fun `the second program of a workspace reads the bindings of the first, and its gen is the same as without them`(@TempDir tmp: Path) {
        val ws = workspace(tmp)
        val first = build(ws.resolve("a1"))
        assertTrue(cacheLines(first).isNotEmpty() && cacheLines(first).all { it.startsWith("miss ") }, first.toString())
        assertTrue("miss example.com/godep/g" in cacheLines(first) && "miss strings" in cacheLines(first), first.toString())
        assertTrue(Files.isDirectory(ws.resolve("build/gokt/cache")), "the workspace's cache")
        assertFalse(Files.exists(ws.resolve("a1/build/gokt/cache")), "not a cache of its own")
        assertTrue(first.toString().contains("gokt: binding cache ${ws.resolve("build/gokt/cache")} (shared by the projects of ${ws.resolve("go.work")})"), first.toString())

        val second = build(ws.resolve("a2"))
        assertEquals(cacheLines(first).map { it.replace("miss ", "hit ") }, cacheLines(second), "a2 binds nothing: $second")
        val gen = tree(ws.resolve("a2/gen"))
        val stubs = tree(ws.resolve("a2/build/gokt/bindings"))
        assertTrue(gen.getValue("greet/Greet.go").contains("g.Shout("), gen.toString())

        // the same build of a2 with no cache at all: byte-identical gen/ and stubs (DoD 6)
        ws.resolve("build").toFile().deleteRecursively()
        ws.resolve("a2/build").toFile().deleteRecursively()
        ws.resolve("a2/gen").toFile().deleteRecursively()
        val cold = build(ws.resolve("a2"), noCache = true)
        assertTrue(cacheLines(cold).all { it.startsWith("miss ") }, cold.toString())
        assertEquals(gen, tree(ws.resolve("a2/gen")))
        assertEquals(stubs, tree(ws.resolve("a2/build/gokt/bindings")))
    }

    @Test
    fun `a program whose Go module has other content, or a project outside the workspace, does not read those bindings`(@TempDir tmp: Path) {
        val ws = workspace(tmp)
        build(ws.resolve("a1"))
        // a2 replaces the module with another directory: other files, another API
        write(ws.resolve("godep2/go.mod"), "module example.com/godep\n\ngo 1.26\n")
        write(ws.resolve("godep2/g/g.go"), "package g\n\n// Shout is the loud form of s.\nfunc Shout(s string) string { return s + \"!!\" }\n\n// Whisper is new.\nfunc Whisper(s string) string { return s }\n")
        write(ws.resolve("a2/go.mod"), "module example.com/a2\n\ngo 1.26\n\nrequire example.com/godep v0.0.0\n\nreplace example.com/godep => ../godep2\n")
        val other = build(ws.resolve("a2"))
        assertTrue("miss example.com/godep/g" in cacheLines(other), other.toString())
        assertTrue("hit strings" in cacheLines(other), other.toString())
        assertTrue(tree(ws.resolve("a2/build/gokt/bindings")).values.any { it.contains("whisper") }, "a2's stubs come from its own module")
        assertFalse(tree(ws.resolve("a1/build/gokt/bindings")).values.any { it.contains("whisper") })

        // the same files at the first place again: a1's bindings, also from a2 (the replace is written as another path)
        write(ws.resolve("a2/go.mod"), "module example.com/a2\n\ngo 1.26\n\nrequire example.com/godep v0.0.0\n\nreplace example.com/godep => ./../godep\n")
        val back = build(ws.resolve("a2"))
        assertTrue(cacheLines(back).all { it.startsWith("hit ") }, back.toString())

        // an edit of the module after a1 was built: a miss for the package of the module
        write(ws.resolve("godep/g/g.go"), "package g\n\n// Shout is the loud form of s.\nfunc Shout(s string) string { return s + \"?\" }\n")
        val edited = build(ws.resolve("a1"))
        assertTrue("miss example.com/godep/g" in cacheLines(edited) && "hit strings" in cacheLines(edited), edited.toString())

        // a project that the go.work does not list keeps its own cache
        Files.writeString(ws.resolve("go.work"), Files.readString(ws.resolve("go.work")).replace("use ./a2\n", ""))
        ws.resolve("a2/build").toFile().deleteRecursively()
        val outside = build(ws.resolve("a2"), noCache = true)
        assertTrue(cacheLines(outside).all { it.startsWith("miss ") }, outside.toString())
        assertTrue(Files.isDirectory(ws.resolve("a2/build/gokt/cache")))
    }
}
