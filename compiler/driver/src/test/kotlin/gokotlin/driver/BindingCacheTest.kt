package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name

class BindingCacheTest {
    /** Fake gokt-bind: appends one line per invocation to [counter] and writes `<out>/<pkg>.json` per package. */
    private fun fakeBind(dir: Path, counter: Path): Path {
        val script = dir.resolve("bin").also { Files.createDirectories(it) }.resolve("gokt-bind")
        Files.writeString(script, """
            |#!/bin/sh
            |echo call >> '$counter'
            |out=""
            |while [ $# -gt 0 ]; do
            |  case "$1" in
            |    -dir) shift ;;
            |    -out) out="$2"; shift ;;
            |    -*) ;;
            |    *) printf '{"schemaVersion":1,"package":"%s"}\n' "$1" > "${'$'}out/$(echo "$1" | tr / _).json" ;;
            |  esac
            |  shift
            |done
            |""".trimMargin())
        script.toFile().setExecutable(true)
        return script
    }

    /** Fake gokt-bind that always fails with [stderr] (exit 1), still counting invocations. */
    private fun failingBind(dir: Path, counter: Path, stderr: String): Path {
        val script = dir.resolve("bin").also { Files.createDirectories(it) }.resolve("gokt-bind")
        Files.writeString(script, """
            |#!/bin/sh
            |echo call >> '$counter'
            |echo '$stderr' >&2
            |exit 1
            |""".trimMargin())
        script.toFile().setExecutable(true)
        return script
    }

    private fun module(dir: Path, goMod: String = "module example.com/app\n\ngo 1.26\n", goSum: String? = "") : Path {
        val mod = dir.resolve("mod").also { Files.createDirectories(it) }
        Files.writeString(mod.resolve("go.mod"), goMod)
        if (goSum != null) Files.writeString(mod.resolve("go.sum"), goSum)
        return mod
    }

    private fun calls(counter: Path): Int = if (Files.exists(counter)) Files.readAllLines(counter).size else 0

    private fun relativeFiles(root: Path): List<String> =
        if (!Files.exists(root)) emptyList()
        else Files.walk(root).use { s -> s.filter { Files.isRegularFile(it) }.map { root.relativize(it).toString() }.toList() }.sorted()

    @Test
    fun `second run with identical go_mod and go_sum is a hit and does not invoke gokt-bind`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val runner = BindRunner(fakeBind(dir, counter))
        val mod = module(dir, goSum = "example.com/x v1.0.0 h1:abc\n")
        val logs = ArrayList<String>()
        val cache = BindingCache(dir.resolve("cache"), runner, { "go1.27.2" }, log = logs::add)

        val first = cache.bind(mod, listOf("net/http"))
        assertEquals(1, calls(counter))
        assertEquals(listOf("bind cache miss net/http"), logs)

        logs.clear()
        val second = cache.bind(mod, listOf("net/http"))
        assertEquals(1, calls(counter), "fake gokt-bind must not run on a hit")
        assertEquals(listOf("bind cache hit net/http"), logs)
        assertEquals(first, second)
        assertTrue(Files.readString(second.single()).contains("net/http"))
    }

    @Test
    fun `a bind that writes go_sum does not make the next build miss, and a package of a second pass is logged once (P-87)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        // the go tool of a bind (go list -mod=mod) adds the checksums of the packages it loads to go.sum in the module directory
        val script = dir.resolve("bin").also { Files.createDirectories(it) }.resolve("gokt-bind")
        Files.writeString(script, """
            |#!/bin/sh
            |echo call >> '$counter'
            |out=""
            |while [ $# -gt 0 ]; do
            |  case "$1" in
            |    -dir) shift ;;
            |    -out) out="$2"; shift ;;
            |    -*) ;;
            |    *) printf '{"schemaVersion":1,"package":"%s"}\n' "$1" > "${'$'}out/$(echo "$1" | tr / _).json" ;;
            |  esac
            |  shift
            |done
            |echo "example.com/x v1.0.0 h1:abc" >> go.sum
            |""".trimMargin())
        script.toFile().setExecutable(true)
        val mod = module(dir, goSum = null)
        val logs = ArrayList<String>()
        val cache = BindingCache(dir.resolve("cache"), BindRunner(script), { "go1.27.2" }, log = logs::add)

        cache.bind(mod, listOf("strings"))
        assertEquals(listOf("bind cache miss strings"), logs)
        assertTrue(Files.isRegularFile(mod.resolve("go.sum")), "the fake bind wrote go.sum")

        logs.clear()
        cache.bind(mod, listOf("strings"))
        assertEquals(listOf("bind cache hit strings"), logs, "the build after the first one hits")
        assertEquals(1, calls(counter), "no bind for a hit")
    }

    @Test
    fun `editing go_sum is not a key, changing the go version or the schema version is a miss (ADR-0036)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val runner = BindRunner(fakeBind(dir, counter))
        val mod = module(dir, goSum = "")
        val cacheRoot = dir.resolve("cache")
        var goVer = "go1.27.2"
        val logs = ArrayList<String>()
        val cache = BindingCache(cacheRoot, runner, { goVer }, log = logs::add)

        cache.bind(mod, listOf("encoding/json"))
        assertEquals(1, calls(counter))

        Files.writeString(mod.resolve("go.sum"), "example.com/y v1.2.3 h1:def\n")
        logs.clear()
        cache.bind(mod, listOf("encoding/json"))
        assertEquals(1, calls(counter), "go.sum is not a key: the go tool writes it during a bind (ADR-0036)")
        assertEquals(listOf("bind cache hit encoding/json"), logs)

        Files.writeString(mod.resolve("go.mod"), "module example.com/app\n\ngo 1.26\n\n// edited\n")
        cache.bind(mod, listOf("encoding/json"))
        assertEquals(2, calls(counter), "go.mod edit must miss")

        goVer = "go1.28.0"
        cache.bind(mod, listOf("encoding/json"))
        assertEquals(3, calls(counter), "go version change must miss")

        val bumped = BindingCache(cacheRoot, runner, { goVer }, schemaVersion = BindingCache.SCHEMA_VERSION + 1, log = logs::add)
        bumped.bind(mod, listOf("encoding/json"))
        assertEquals(4, calls(counter), "schema version bump must miss")
    }

    @Test
    fun `an upgraded gokt-bind does not read the entries of the old one (P-132, Q204)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val script = fakeBind(dir, counter)
        val mod = module(dir)
        val cacheRoot = dir.resolve("cache")
        val logs = ArrayList<String>()
        fun cache() = BindingCache(cacheRoot, BindRunner(script), { "go1.27.2" }, log = logs::add)

        cache().bind(mod, listOf("encoding/json"))
        cache().bind(mod, listOf("encoding/json"))
        assertEquals(1, calls(counter), "the same binary hits")

        // the upgrade: another binary at the same path
        Files.writeString(script, Files.readString(script) + "# gokt-bind 0.2.1\n")
        logs.clear()
        cache().bind(mod, listOf("encoding/json"))
        assertEquals(2, calls(counter), "another gokt-bind must miss")
        assertEquals(listOf("bind cache miss encoding/json"), logs)
        cache().bind(mod, listOf("encoding/json"))
        assertEquals(2, calls(counter), "and the new one then hits")
    }

    @Test
    fun `a go_mod that the bind rewrites is reported and the next build hits (P-132, Q422)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val script = dir.resolve("bin").also { Files.createDirectories(it) }.resolve("gokt-bind")
        Files.writeString(script, """
            |#!/bin/sh
            |echo call >> '$counter'
            |out=""; mod=""
            |while [ $# -gt 0 ]; do
            |  case "$1" in
            |    -dir) mod="$2"; shift ;;
            |    -out) out="$2"; shift ;;
            |    -*) ;;
            |    *) printf '{"schemaVersion":1,"package":"%s"}\n' "$1" > "${'$'}out/$(echo "$1" | tr / _).json" ;;
            |  esac
            |  shift
            |done
            |grep -q pinned "${'$'}mod/go.mod" || printf 'require example.com/pinned v1.0.0\n' >> "${'$'}mod/go.mod"
            |""".trimMargin())
        script.toFile().setExecutable(true)
        val mod = module(dir)
        val logs = ArrayList<String>()
        val cache = BindingCache(dir.resolve("cache"), BindRunner(script), { "go1.27.2" }, log = logs::add)

        cache.bind(mod, listOf("encoding/json"))
        assertTrue(logs.any { it.startsWith("go.mod was rewritten") }, logs.toString())
        logs.clear()
        cache.bind(mod, listOf("encoding/json"))
        assertEquals(1, calls(counter), "the key of the rewritten go.mod hits")
        assertEquals(listOf("bind cache hit encoding/json"), logs)
    }

    @Test
    fun `failing bind leaves no cache entry and surfaces stderr`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val stderr = "go: no required module provides package example.com/missing"
        val runner = BindRunner(failingBind(dir, counter, stderr))
        val cacheRoot = dir.resolve("cache")
        val cache = BindingCache(cacheRoot, runner, { "go1.27.2" }, log = {})

        val e = assertThrows(BindException::class.java) { cache.bind(module(dir), listOf("example.com/missing")) }
        assertTrue(e.message!!.contains(stderr), e.message)
        assertEquals(1, calls(counter))
        assertTrue(relativeFiles(cacheRoot).isEmpty(), relativeFiles(cacheRoot).toString())
    }

    @Test
    fun `bind that writes no file for a package leaves no entry`(@TempDir dir: Path) {
        val script = dir.resolve("bin").also { Files.createDirectories(it) }.resolve("gokt-bind")
        Files.writeString(script, "#!/bin/sh\nexit 0\n")
        script.toFile().setExecutable(true)
        val cacheRoot = dir.resolve("cache")
        val cache = BindingCache(cacheRoot, BindRunner(script), { "go1.27.2" }, log = {})

        assertThrows(BindException::class.java) { cache.bind(module(dir), listOf("net/http")) }
        assertTrue(relativeFiles(cacheRoot).isEmpty(), relativeFiles(cacheRoot).toString())
    }

    @Test
    fun `cache dir contents and returned paths are deterministic`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val runner = BindRunner(fakeBind(dir, counter))
        val mod = module(dir)
        val a = dir.resolve("a")
        val b = dir.resolve("b")

        val pathsA = BindingCache(a, runner, { "go1.27.2" }, log = {}).bind(mod, listOf("net/http", "encoding/json"))
        val pathsB = BindingCache(b, runner, { "go1.27.2" }, log = {}).bind(mod, listOf("encoding/json", "net/http"))

        assertEquals(listOf("encoding_json.json", "net_http.json"), pathsA.map { it.fileName.name })
        assertEquals(pathsA.map { it.fileName.name }, pathsB.map { it.fileName.name })
        assertEquals(relativeFiles(a), relativeFiles(b))
        assertEquals(2, relativeFiles(a).size)
        assertFalse(relativeFiles(a).any { it.contains("tmp-") }, "temp dirs must be removed")
    }

    @Test
    fun `runner resolves the binary from the constructor, then GOKT_BIND, then PATH`(@TempDir dir: Path) {
        val explicit = dir.resolve("explicit")
        val fromEnv = dir.resolve("from-env")
        val pathDir = dir.resolve("pathdir").also { Files.createDirectories(it) }
        val onPath = pathDir.resolve("gokt-bind").also { Files.writeString(it, "#!/bin/sh\n"); it.toFile().setExecutable(true) }

        assertEquals(explicit, BindRunner(explicit, mapOf("GOKT_BIND" to fromEnv.toString())).resolveBinary())
        assertEquals(fromEnv, BindRunner(null, mapOf("GOKT_BIND" to fromEnv.toString(), "PATH" to pathDir.toString())).resolveBinary())
        assertEquals(onPath, BindRunner(null, mapOf("PATH" to pathDir.toString())).resolveBinary())
        assertThrows(BindException::class.java) { BindRunner(null, mapOf("PATH" to dir.toString())).resolveBinary() }
    }

    @Test
    fun `editing a file of a local replace target, or GOFLAGS, GOTOOLCHAIN or GOPROXY, is a miss, a remote replace is not read (P-04, Q36)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val runner = BindRunner(fakeBind(dir, counter))
        val local = Files.createDirectories(dir.resolve("local"))
        Files.writeString(local.resolve("a.go"), "package local\n")
        val mod = module(dir, goMod = "module example.com/app\n\ngo 1.26\n\nreplace example.com/local => ../local\n\nreplace example.com/other v1.0.0 => example.org/fork v1.0.1\n")
        val logs = ArrayList<String>()
        fun cache(env: Map<String, String> = emptyMap()) = BindingCache(dir.resolve("cache"), runner, { "go1.27.2" }, log = logs::add, env = env)

        cache().bind(mod, listOf("example.com/local"))
        assertEquals(1, calls(counter))
        cache().bind(mod, listOf("example.com/local"))
        assertEquals(1, calls(counter), "nothing changed: a hit")

        Files.writeString(local.resolve("a.go"), "package local\n\nfunc F() {}\n")
        cache().bind(mod, listOf("example.com/local"))
        assertEquals(2, calls(counter), "a replaced module edit must miss")
        Files.writeString(local.resolve("b.go"), "package local\n")
        cache().bind(mod, listOf("example.com/local"))
        assertEquals(3, calls(counter), "a new file in a replaced module must miss")

        for ((i, env) in listOf(mapOf("GOFLAGS" to "-mod=vendor"), mapOf("GOTOOLCHAIN" to "go1.26.0"), mapOf("GOPROXY" to "off")).withIndex()) {
            cache(env).bind(mod, listOf("example.com/local"))
            assertEquals(4 + i, calls(counter), "$env must miss")
            cache(env).bind(mod, listOf("example.com/local"))
            assertEquals(4 + i, calls(counter), "$env again is a hit")
        }
        cache(mapOf("HOME" to "/x", "GOWORK" to "off")).bind(mod, listOf("example.com/local"))
        assertEquals(6, calls(counter), "variables that are not in the key do not miss")
    }

    // ---- P-183 (GK-042): closure keys, one cache directory for the projects of a workspace

    /** A second module directory [name] below [dir] with its own go.mod (another module line, another require). */
    private fun otherModule(dir: Path, name: String, goMod: String): Path =
        dir.resolve(name).also { Files.createDirectories(it); Files.writeString(it.resolve("go.mod"), goMod) }

    @Test
    fun `two projects whose packages have the same closure share the entries, whatever their go_mod says (P-183)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val runner = BindRunner(fakeBind(dir, counter))
        val a = otherModule(dir, "a", "module example.com/a\n\ngo 1.26\n\nrequire example.com/lib v1.0.0\n")
        val b = otherModule(dir, "b", "module example.com/b\n\ngo 1.26.0\n\nrequire (\n\texample.com/lib v1.0.0\n\texample.com/other v0.3.0\n)\n")
        val closures = mapOf("example.com/lib/x" to "lib@v1.0.0", "strings" to "")
        val logs = ArrayList<String>()
        fun cache() = BindingCache(dir.resolve("shared"), runner, { "go1.27.2" }, log = logs::add, closureKeys = { ps -> closures.filterKeys { it in ps } })

        val first = cache().bind(a, listOf("example.com/lib/x", "strings"))
        assertEquals(1, calls(counter))
        logs.clear()
        val second = cache().bind(b, listOf("strings", "example.com/lib/x"))
        assertEquals(1, calls(counter), "the second project reads the entries of the first")
        assertEquals(listOf("bind cache hit strings", "bind cache hit example.com/lib/x"), logs)
        assertEquals(first, second)
    }

    @Test
    fun `another closure, or a package without a closure key, is a miss in the shared directory (P-183)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val runner = BindRunner(fakeBind(dir, counter))
        val a = otherModule(dir, "a", "module example.com/a\n\ngo 1.26\n")
        val b = otherModule(dir, "b", "module example.com/b\n\ngo 1.26\n")
        var closures = mapOf("example.com/lib/x" to "lib@v1.0.0")
        val logs = ArrayList<String>()
        fun cache() = BindingCache(dir.resolve("shared"), runner, { "go1.27.2" }, log = logs::add, closureKeys = { ps -> closures.filterKeys { it in ps } })

        cache().bind(a, listOf("example.com/lib/x", "example.com/a/own"))
        assertEquals(1, calls(counter))
        // b selects another version of a module of the closure: its bindings differ
        closures = mapOf("example.com/lib/x" to "lib@v1.1.0")
        logs.clear()
        cache().bind(b, listOf("example.com/lib/x"))
        assertEquals(2, calls(counter), "another closure must miss")
        assertEquals(listOf("bind cache miss example.com/lib/x"), logs)
        // a package without a closure key is keyed by the go.mod of its project: never shared
        logs.clear()
        cache().bind(b, listOf("example.com/a/own"))
        assertEquals(3, calls(counter), "a package keyed by go.mod is not read by another project")
        cache().bind(a, listOf("example.com/a/own"))
        assertEquals(3, calls(counter), "and its own project hits")
        // a closure key that cannot be computed (go list failed) falls back to the go.mod key
        val failing = BindingCache(dir.resolve("shared"), runner, { "go1.27.2" }, log = logs::add, closureKeys = { throw IllegalStateException("go list failed") })
        failing.bind(a, listOf("example.com/a/own"))
        assertEquals(3, calls(counter), "the go.mod key of a still hits")
    }

    @Test
    fun `a closure that the bind's go_mod rewrite moved is not stored under the old closure (P-183)`(@TempDir dir: Path) {
        val counter = dir.resolve("calls")
        val script = dir.resolve("bin").also { Files.createDirectories(it) }.resolve("gokt-bind")
        // the bind adds a requirement (go list -mod=mod), which raises a module of the closure of example.com/lib/x
        Files.writeString(script, """
            |#!/bin/sh
            |echo call >> '$counter'
            |out=""; mod=""
            |while [ $# -gt 0 ]; do
            |  case "$1" in
            |    -dir) mod="$2"; shift ;;
            |    -out) out="$2"; shift ;;
            |    -*) ;;
            |    *) printf '{"schemaVersion":1,"package":"%s"}\n' "$1" > "${'$'}out/$(echo "$1" | tr / _).json" ;;
            |  esac
            |  shift
            |done
            |grep -q pinned "${'$'}mod/go.mod" || printf 'require example.com/pinned v1.0.0\n' >> "${'$'}mod/go.mod"
            |""".trimMargin())
        script.toFile().setExecutable(true)
        val a = otherModule(dir, "a", "module example.com/a\n\ngo 1.26\n")
        val b = otherModule(dir, "b", "module example.com/b\n\ngo 1.26\n")
        // the closure of x moves with the rewrite of a's go.mod, the one of strings does not
        fun closures(mod: Path) = if (Files.readString(mod.resolve("go.mod")).contains("pinned")) mapOf("example.com/lib/x" to "lib@v1.2.0", "strings" to "") else mapOf("example.com/lib/x" to "lib@v1.0.0", "strings" to "")
        val logs = ArrayList<String>()
        fun cache(mod: Path) = BindingCache(dir.resolve("shared"), BindRunner(script), { "go1.27.2" }, log = logs::add, closureKeys = { ps -> closures(mod).filterKeys { it in ps } })

        val bound = cache(a).bind(a, listOf("example.com/lib/x", "strings"))
        assertTrue(logs.any { it.startsWith("go.mod was rewritten") }, logs.toString())
        assertTrue(bound.all { Files.isRegularFile(it) }, bound.toString())
        // b still has the old closure of x: the entry bound with the new one must not be read for it; strings is the same and hits
        Files.writeString(b.resolve("go.mod"), "module example.com/b\n\ngo 1.26\n\nrequire example.com/pinned v1.0.0 // pinned\n")
        logs.clear()
        cache(a).bind(a, listOf("example.com/lib/x", "strings"))
        assertEquals(listOf("bind cache hit example.com/lib/x", "bind cache hit strings"), logs, "the project itself hits with its new closure")
        val old = BindingCache(dir.resolve("shared"), BindRunner(script), { "go1.27.2" }, log = logs::add, closureKeys = { ps -> mapOf("example.com/lib/x" to "lib@v1.0.0", "strings" to "").filterKeys { it in ps } })
        logs.clear()
        old.bind(b, listOf("example.com/lib/x", "strings"))
        assertEquals(listOf("bind cache miss example.com/lib/x", "bind cache hit strings"), logs, "an entry is stored only under the closure it was bound with")
    }
}
