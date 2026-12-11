package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * P-145 (ADR-0045): the dependency graph of `gokt.yaml` (`path:` and `module:`), the boundary rules of ADR-0045 #5 and the build digest. `module:` dependencies are fetched with `go mod download`
 * from a local file:// Go proxy that each test writes ([Proxy]), with an own module cache, the checksum database off: no network.
 */
class DependenciesTest {
    private val bindDir: Path = Path.of(System.getProperty("gokt.bindDir"))

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    // ---- fixtures

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    /** A gokotlin project: `go.mod`, `gokt.yaml` when [yaml] is given, and [files] (path below the project -> text). */
    private fun project(dir: Path, module: String, yaml: String?, files: Map<String, String>, goMod: String = "module $module\n\ngo 1.26\n"): Path {
        write(dir.resolve("go.mod"), goMod)
        if (yaml != null) write(dir.resolve("gokt.yaml"), yaml)
        for ((p, t) in files) write(dir.resolve(p), t)
        return dir
    }

    private val greeter = mapOf("src/main/kotlin/greet/Greet.kt" to "package greet\n\nfun hello(name: String): String = \"hello \" + name\n\ninternal fun secret(): Int = 42\n\ninternal class Hidden(val n: Int)\n\nclass Open internal constructor(val n: Int) {\n    internal val inner = n\n    internal fun helper() = n\n}\n\nfun open(n: Int) = Open(n)\n")

    private fun app(dir: Path, yaml: String, main: String = "package app\n\nimport greet.hello\n\nfun main() {\n    println(hello(\"x\"))\n}\n", files: Map<String, String> = emptyMap()) =
        project(dir, "example.com/app", yaml, mapOf("src/main/kotlin/app/Main.kt" to main) + files)

    private fun layoutError(dir: Path, env: Map<String, String> = System.getenv()): String = assertThrows<ProjectException> { ProjectLayout.load(dir, env = env) }.message!!

    /** A file:// Go proxy below [dir] and the environment that uses it (own module cache, no checksum database, offline otherwise). */
    private class Proxy(val dir: Path, val cache: Path) {
        val env: Map<String, String> get() = System.getenv() + mapOf(
            "GOPROXY" to dir.toUri().toString().trimEnd('/'), "GOMODCACHE" to cache.toString(), "GOSUMDB" to "off", "GONOSUMDB" to "*", "GOFLAGS" to "-mod=mod", "GOWORK" to "off", "GOTOOLCHAIN" to "local",
        )

        /** Publishes [module]@[version] with the project [files] at the root of the zip (as the proxy serves the tag of a gokotlin project). */
        fun publish(module: String, version: String, goMod: String, yaml: String?, files: Map<String, String>) {
            val v = dir.resolve(module).resolve("@v")
            Files.createDirectories(v)
            Files.writeString(v.resolve("$version.info"), "{\"Version\":\"$version\",\"Time\":\"2024-01-01T00:00:00Z\"}")
            Files.writeString(v.resolve("$version.mod"), goMod)
            val listFile = v.resolve("list")
            Files.writeString(listFile, (if (Files.exists(listFile)) Files.readString(listFile) else "") + version + "\n")
            ZipOutputStream(Files.newOutputStream(v.resolve("$version.zip"))).use { zip ->
                val all = linkedMapOf("go.mod" to goMod)
                if (yaml != null) all["gokt.yaml"] = yaml
                all += files
                for ((p, t) in all) { zip.putNextEntry(ZipEntry("$module@$version/$p")); zip.write(t.toByteArray()); zip.closeEntry() }
            }
        }
    }

    private fun proxy(root: Path) = Proxy(root.resolve("proxy").also { Files.createDirectories(it) }, root.resolve("modcache"))

    private fun libFiles(pkg: String, body: String) = mapOf("src/main/kotlin/${pkg.replace('.', '/')}/Lib.kt" to "package $pkg\n\n$body\n")

    private fun goModOf(module: String, vararg requires: String) = "module $module\n\ngo 1.26\n" + if (requires.isEmpty()) "" else "\nrequire (\n" + requires.joinToString("") { "\t$it\n" } + ")\n"

    // ---- path dependencies

    @Test
    fun `a path dependency adds its sources, packages and Go targets to the project`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter)
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val layout = ProjectLayout.load(tmp.resolve("app"))
        assertEquals(1, layout.libraries.size)
        val lib = layout.libraries.single()
        assertEquals("path: ../lib", lib.name)
        assertEquals("example.com/greet", lib.module)
        assertTrue(lib.isPath)
        assertEquals(tmp.resolve("lib").toRealPath(), lib.dir.toRealPath())
        assertEquals(listOf(tmp.resolve("app/src/main/kotlin/app/Main.kt")), layout.appSources)
        assertEquals(setOf(lib.sources.single()), layout.librarySources)
        assertEquals("path: ../lib", layout.libraryOf.getValue(lib.sources.single()))
        assertEquals(layout.sources.last(), lib.sources.single(), "the library files come last")
        assertEquals(listOf("app", "greet"), layout.kotlinPackages)
        assertEquals("example.com/app/gen/greet", layout.target("greet").importPath, "a library package is generated like the project's own")
        assertEquals(tmp.resolve("app/gen/greet"), layout.target("greet").dir)
        assertEquals("main", layout.target("app").name)
    }

    @Test
    fun `the source directory of the library comes from its own gokt yaml and its tests are not compiled`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", "source: kt\ntest: tt\n", mapOf("kt/greet/Greet.kt" to "package greet\n\nfun hello(n: String) = n\n", "tt/greet/GreetTest.kt" to "package greet\n\nclass GreetTest\n", "src/main/kotlin/other/Other.kt" to "package other\n"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val layout = ProjectLayout.load(tmp.resolve("app"), tests = true)
        assertEquals(listOf("kt/greet/Greet.kt"), layout.libraries.single().sources.map { tmp.resolve("lib").relativize(it).toString() })
        assertEquals(listOf("app", "greet"), layout.kotlinPackages)
        assertFalse(layout.sources.any { it.toString().endsWith("GreetTest.kt") })
    }

    @Test
    fun `dependency problems are errors that name the dependency`(@TempDir tmp: Path) {
        app(tmp.resolve("a1"), "dependencies:\n  - path: ../nowhere\n")
        assertTrue(layoutError(tmp.resolve("a1")).startsWith("gokt.yaml:2: path: ../nowhere: "), layoutError(tmp.resolve("a1")))

        Files.createDirectories(tmp.resolve("empty"))
        app(tmp.resolve("a2"), "dependencies:\n  - path: ../empty\n")
        assertTrue(layoutError(tmp.resolve("a2")).contains("has no go.mod"), layoutError(tmp.resolve("a2")))

        project(tmp.resolve("nosrc"), "example.com/nosrc", null, emptyMap())
        app(tmp.resolve("a3"), "dependencies:\n  - path: ../nosrc\n")
        assertTrue(layoutError(tmp.resolve("a3")).contains("no Kotlin sources"), layoutError(tmp.resolve("a3")))

        project(tmp.resolve("badyaml"), "example.com/badyaml", "sorce: x\n", greeter)
        app(tmp.resolve("a4"), "dependencies:\n  - path: ../badyaml\n")
        assertTrue(layoutError(tmp.resolve("a4")).startsWith("path: ../badyaml: gokt.yaml:1: unknown key 'sorce'"), layoutError(tmp.resolve("a4")))
    }

    // ---- ADR-0045 #5: the diagnostics

    @Test
    fun `a library with fun main is an error`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, mapOf("src/main/kotlin/greet/Main.kt" to "package greet\n\nfun main() {\n    println(\"x\")\n}\n"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val m = layoutError(tmp.resolve("app"))
        assertTrue(m.startsWith("path: ../lib: ") && m.contains("Main.kt declares fun main: a dependency is a library"), m)
    }

    @Test
    fun `a Kotlin package declared in the project and in a library, or in two libraries, is an error naming both places`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter)
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", files = mapOf("src/main/kotlin/greet/Mine.kt" to "package greet\n\nfun mine() = 1\n"))
        val m = layoutError(tmp.resolve("app"))
        assertTrue(m.startsWith("the Kotlin package greet is declared in the project (src/main/kotlin/greet/Mine.kt) and in path: ../lib ("), m)

        project(tmp.resolve("lib2"), "example.com/greet2", null, greeter)
        app(tmp.resolve("app2"), "dependencies:\n  - path: ../lib\n  - path: ../lib2\n")
        val m2 = layoutError(tmp.resolve("app2"))
        assertTrue(m2.startsWith("the Kotlin package greet is declared in path: ../lib (") && m2.contains(") and in path: ../lib2 ("), m2)
    }

    @Test
    fun `a Go import of a Go module that is also a gokotlin dependency is an error with the hint`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet-lib", null, greeter)
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", main = "package app\n\nimport go.example.com.greet_lib.greet.Hello\nimport greet.hello\n\nfun main() {\n    println(hello(\"x\"))\n}\n")
        val m = layoutError(tmp.resolve("app"))
        assertTrue(m.contains("Main.kt:3:1: error: 'import go.example.com.greet_lib.greet.Hello' is a Go import of example.com/greet-lib, which is a gokotlin dependency (path: ../lib): use its Kotlin API"), m)
    }

    @Test
    fun `P-205 the boundary reads fun main and the Go names from the parsed files, not from comments or strings`(@TempDir tmp: Path) {
        // a library whose main is `suspend fun main` (the regex wanted `fun main(` at the start of a line)
        project(tmp.resolve("lib"), "example.com/greet-lib", null, greeter + mapOf("src/main/kotlin/greet/Main.kt" to "package greet\n\nsuspend fun main() {}\n"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        assertTrue(layoutError(tmp.resolve("app")).contains("Main.kt declares fun main: a dependency is a library"), layoutError(tmp.resolve("app")))

        // a Go import with a trailing comment and over two lines, a qualified Go name, and the same names in a comment and a string (no error)
        project(tmp.resolve("lib2"), "example.com/greet-lib", null, greeter)
        val main = "package app\n\nimport go.example.com.greet_lib.greet.Hello // the Go type\nimport go.example.com\n    .greet_lib.greet.World\nimport greet.hello\n\n" +
            "// go.example.com.greet_lib.greet.hello in a comment\nfun main() {\n    println(hello(\"go.example.com.greet_lib.greet.x\"))\n    println(go.example.com.greet_lib.greet.hello(\"y\"))\n}\n"
        app(tmp.resolve("app2"), "dependencies:\n  - path: ../lib2\n", main = main)
        val m = layoutError(tmp.resolve("app2"))
        val errors = m.lines().filter { it.contains(": error: ") }
        assertEquals(3, errors.size, m)
        assertTrue(errors[0].endsWith("Main.kt:3:1: error: 'import go.example.com.greet_lib.greet.Hello' is a Go import of example.com/greet-lib, which is a gokotlin dependency (path: ../lib2): use its Kotlin API (import its Kotlin packages), a Go import would be a second copy of its types"), m)
        assertTrue(errors[1].endsWith("Main.kt:4:1: error: 'import go.example.com.greet_lib.greet.World' is a Go import of example.com/greet-lib, which is a gokotlin dependency (path: ../lib2): use its Kotlin API (import its Kotlin packages), a Go import would be a second copy of its types"), m)
        assertTrue(errors[2].endsWith("Main.kt:11:13: error: 'go.example.com.greet_lib.greet.hello' names a Go package of example.com/greet-lib, which is a gokotlin dependency (path: ../lib2): use its Kotlin API (import its Kotlin packages), a Go name would be a second copy of its types"), m)
    }

    @Test
    fun `the same Go module twice is an error`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter)
        project(tmp.resolve("copy"), "example.com/greet", null, libFiles("greet2", "fun x() = 1"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n  - path: ../copy\n")
        assertTrue(layoutError(tmp.resolve("app")).startsWith("gokt.yaml:3: path: ../copy and path: ../lib are the same Go module example.com/greet"), layoutError(tmp.resolve("app")))
    }

    @Test
    fun `a path entry inside a path library is an error, path entries are only honoured in the project that is built`(@TempDir tmp: Path) {
        project(tmp.resolve("base"), "example.com/base", null, libFiles("base", "fun b() = 1"))
        project(tmp.resolve("lib"), "example.com/greet", "dependencies:\n  - path: ../base\n", greeter)
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val m = layoutError(tmp.resolve("app"))
        assertTrue(m.startsWith("path: ../lib: gokt.yaml:2: 'path: ../base' is not allowed in a dependency: path: entries are only honoured in the project that is built"), m)
    }

    @Test
    fun `a path entry inside a fetched library is an error`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        p.publish("example.com/fetched", "v1.0.0", goModOf("example.com/fetched"), "dependencies:\n  - path: ../elsewhere\n", libFiles("fetched", "fun f() = 1"))
        app(tmp.resolve("app"), "dependencies:\n  - module: example.com/fetched@v1.0.0\n")
        val m = layoutError(tmp.resolve("app"), p.env)
        assertTrue(m.startsWith("example.com/fetched@v1.0.0: gokt.yaml:2: 'path: ../elsewhere' is not allowed in a dependency"), m)
    }

    private fun internalUse(tmp: Path, body: String): String {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter)
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", main = "package app\n\nimport greet.*\n\nfun main() {\n$body\n}\n")
        val log = Captured()
        val outcome = Gokt.build(tmp.resolve("app"), log.stream, bindDir, noCache = true)
        assertEquals(1, outcome.exitCode, log.toString())
        return log.toString()
    }

    @Test
    fun `the project cannot use an internal declaration of a dependency`(@TempDir tmp: Path) {
        val log = internalUse(tmp, "    println(hello(\"x\"))\n    println(secret())")
        assertTrue(Regex("""src/main/kotlin/app/Main\.kt:7:\d+: error: 'secret' is internal in the dependency path: \.\./lib: """).containsMatchIn(log), log)
        assertFalse(log.contains("'hello'"), "public declarations are fine: $log")
    }

    @Test
    fun `internal members, constructors and types of a dependency are closed as well`(@TempDir tmp: Path) {
        val log = internalUse(tmp, "    val o = open(1)\n    println(o.helper())\n    println(o.inner)\n    println(Open(2).n)\n    val h: Hidden? = null\n    println(h)")
        for (line in listOf(7, 8, 9, 10)) assertTrue(Regex("""Main\.kt:$line:\d+: error: """).containsMatchIn(log), "line $line: $log")
        assertTrue(log.contains("'helper' is internal in the dependency path: ../lib"), log)
        assertTrue(log.contains("'inner' is internal"), log)
        assertTrue(log.contains("the constructor of 'Open' is internal"), log)
        assertTrue(log.contains("'Hidden' is internal"), log)
    }

    /** P-171: the library of [greeter] plus `greet/Modes.kt`, and an app whose `Main.kt` is [main]; the build must fail with [errors] (`line:col` -> part of the message) and nothing else. */
    private fun boundary(tmp: Path, main: String, errors: List<Pair<String, String>>) {
        val modes = "package greet\n\ninternal enum class HiddenMode { FAST, SLOW }\n\ninternal annotation class Marker\n\nannotation class Uses(val k: kotlin.reflect.KClass<*>)\n\nopen class Base {\n    internal fun peek(): Hidden = Hidden(1)\n    internal val kept: List<Hidden> = listOf()\n    fun size() = 1\n}\n"
        project(tmp.resolve("lib"), "example.com/greet", null, greeter + mapOf("src/main/kotlin/greet/Modes.kt" to modes))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", main = main)
        val log = Captured()
        val outcome = Gokt.build(tmp.resolve("app"), log.stream, bindDir, noCache = true)
        val text = log.toString()
        val reported = Regex("""Main\.kt:(\d+:\d+): error: (.*)""").findAll(text).map { it.groupValues[1] to it.groupValues[2] }.toList()
        for ((at, message) in errors) assertTrue(reported.any { it.first == at && it.second.contains(message) }, "expected $at $message in:\n$text")
        assertEquals(errors.map { it.first }.toSet(), reported.map { it.first }.toSet(), text)
        assertEquals(if (errors.isEmpty()) 0 else 1, outcome.exitCode, text)
    }

    @Test
    fun `an internal enum entry and an internal type used only as a type argument are reported at the use`(@TempDir tmp: Path) {
        boundary(tmp, "package app\n\nimport greet.*\n\nprivate fun count(xs: List<Hidden>): Int = xs.size\n\nfun main() {\n    println(HiddenMode.FAST)\n    println(count(listOf()))\n}\n", listOf(
            "8:24" to "'FAST' (a member of the internal 'HiddenMode') is internal in the dependency path: ../lib",
            "5:19" to "'Hidden' is internal in the dependency path: ../lib",
            "9:19" to "'Hidden' is internal", // the inferred type argument of listOf()
        ))
    }

    @Test
    fun `internal types are reported in every place a type is named, annotations included`(@TempDir tmp: Path) {
        val main = """
            |package app
            |
            |import greet.*
            |
            |@Marker
            |fun marked() = 1
            |
            |private class Box<T : Comparable<HiddenMode>>(val t: T)
            |
            |private class Holder : Comparable<Map<String, Array<Hidden>>> {
            |    override fun compareTo(other: Map<String, Array<Hidden>>): Int = 0
            |}
            |
            |private fun Hidden.ext() = 1
            |
            |fun main(args: Array<String>) {
            |    val any: Any = args
            |    println(any is List<*> && any as? List<Hidden> != null)
            |    println(emptyList<HiddenMode>().size)
            |    println(HiddenMode.entries.size)
            |}
            |
            |@Uses(Hidden::class)
            |private fun tagged() = ::secret
            |""".trimMargin()
        boundary(tmp, main, listOf(
            "5:1" to "'Marker' is internal in the dependency path: ../lib", // the annotation
            "8:19" to "'HiddenMode' is internal", // a bound of a type parameter (its type argument)
            "10:1" to "'Hidden' is internal", // a supertype's nested type argument
            "11:28" to "'Hidden' is internal", // the overriding function's parameter
            "14:13" to "'Hidden' is internal", // an extension receiver
            "18:31" to "'Hidden' is internal", // as?
            "19:13" to "'HiddenMode' is internal", // an explicit type argument of a call
            "20:24" to "'entries' (a member of the internal 'HiddenMode')", // a member of the internal enum
            "23:7" to "'Hidden' is internal", // a class literal as an annotation argument
            "24:24" to "'secret' is internal", // a callable reference
        ))
    }

    @Test
    fun `a class may extend a public class of a dependency that has internal members, they are not used`(@TempDir tmp: Path) {
        boundary(tmp, "package app\n\nimport greet.*\n\nclass Sub : Base()\n\nfun main() {\n    println(Sub().size())\n}\n", emptyList())
    }

    @Test
    fun `the library itself may use its own internal declarations`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter + mapOf("src/main/kotlin/greet/Use.kt" to "package greet\n\nfun useSecret(): Int = secret() + Hidden(1).n + open(2).helper()\n"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", main = "package app\n\nimport greet.useSecret\n\nfun main() {\n    println(useSecret())\n}\n")
        val log = Captured()
        assertEquals(0, Gokt.build(tmp.resolve("app"), log.stream, bindDir, noCache = true).exitCode, log.toString())
        assertTrue(Files.isRegularFile(tmp.resolve("app/gen/greet/Use.go")), "the library package is generated below the project's gen/")
    }

    // ---- module dependencies: go mod download, MVS

    @Test
    fun `a module dependency is fetched with go mod download and its Kotlin sources are compiled`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        p.publish("example.com/greet", "v1.0.0", goModOf("example.com/greet"), null, greeter)
        app(tmp.resolve("app"), "dependencies:\n  - module: example.com/greet@v1.0.0\n")
        val layout = ProjectLayout.load(tmp.resolve("app"), env = p.env)
        val lib = layout.libraries.single()
        assertEquals("example.com/greet@v1.0.0", lib.name)
        assertEquals("v1.0.0", lib.version)
        assertFalse(lib.isPath)
        assertTrue(lib.dir.startsWith(tmp.resolve("modcache").toRealPath()) || lib.dir.startsWith(tmp.resolve("modcache")), "the sources are read from the module cache: ${lib.dir}")
        assertEquals(listOf("greet/Greet.kt"), lib.sources.map { lib.sourceDir.relativize(it).toString() })
        val log = Captured()
        val outcome = Gokt.build(tmp.resolve("app"), log.stream, bindDir, noCache = true, env = p.env)
        assertEquals(0, outcome.exitCode, log.toString())
        assertTrue(Files.isRegularFile(tmp.resolve("app/gen/greet/Greet.go")), "the module's package is generated below the project's gen/")
        assertEquals(lib.sourceDir.toString() + "\n", Files.readString(tmp.resolve("app/build/gokt/dependencies.txt")), "the IDE reads the source roots from here")
    }

    @Test
    fun `versions resolve across the whole graph, the highest one wins (MVS)`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        p.publish("example.com/a", "v1.0.0", goModOf("example.com/a"), null, libFiles("a", "fun a() = 1"))
        p.publish("example.com/a", "v1.2.0", goModOf("example.com/a"), null, libFiles("a", "fun a() = 2"))
        p.publish("example.com/a", "v1.10.0", goModOf("example.com/a"), null, libFiles("a", "fun a() = 10"))
        p.publish("example.com/b", "v1.0.0", goModOf("example.com/b"), "dependencies:\n  - module: example.com/a@v1.2.0\n", libFiles("b", "fun b() = 1"))
        p.publish("example.com/c", "v0.1.0", goModOf("example.com/c"), "dependencies:\n  - module: example.com/a@v1.10.0\n  - module: example.com/b@v1.0.0\n", libFiles("c", "fun c() = 1"))
        // the project asks for a v1.0.0, b and c; b wants a v1.2.0, c wants a v1.10.0 (higher than v1.2.0 by number, not by string)
        app(tmp.resolve("app"), "dependencies:\n  - module: example.com/a@v1.0.0\n  - module: example.com/b@v1.0.0\n  - module: example.com/c@v0.1.0\n", main = "package app\n\nfun main() {\n    println(1)\n}\n")
        val layout = ProjectLayout.load(tmp.resolve("app"), env = p.env)
        assertEquals(listOf("example.com/a@v1.10.0", "example.com/b@v1.0.0", "example.com/c@v0.1.0"), layout.libraries.map { it.name }, "one library per module, sorted by module path")
        assertEquals(listOf("a", "app", "b", "c"), layout.kotlinPackages)
        assertTrue(Files.readString(layout.libraries.first().sources.single()).contains("a() = 10"))
        // the project's own go.mod is not changed by resolving
        assertEquals("module example.com/app\n\ngo 1.26\n", Files.readString(tmp.resolve("app/go.mod")))
    }

    @Test
    fun `a path dependency stands in for a module of the graph, like a Go replace`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        p.publish("example.com/a", "v1.0.0", goModOf("example.com/a"), null, libFiles("a", "fun a() = 1"))
        p.publish("example.com/b", "v1.0.0", goModOf("example.com/b"), "dependencies:\n  - module: example.com/a@v1.0.0\n", libFiles("b", "fun b() = 1"))
        project(tmp.resolve("a-local"), "example.com/a", null, libFiles("a", "fun a() = 99"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../a-local\n  - module: example.com/b@v1.0.0\n", main = "package app\n\nfun main() {\n    println(1)\n}\n")
        val layout = ProjectLayout.load(tmp.resolve("app"), env = p.env)
        assertEquals(listOf("path: ../a-local", "example.com/b@v1.0.0"), layout.libraries.map { it.name })
        assertTrue(layout.libraries.none { it.name == "example.com/a@v1.0.0" })
    }

    @Test
    fun `a module that cannot be fetched is an error with the reason`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        app(tmp.resolve("app"), "dependencies:\n  - module: example.com/missing@v1.0.0\n")
        val m = layoutError(tmp.resolve("app"), p.env)
        assertTrue(m.startsWith("cannot fetch the dependency example.com/missing@v1.0.0: "), m)

        // a transitive one names who required it
        p.publish("example.com/b", "v1.0.0", goModOf("example.com/b"), "dependencies:\n  - module: example.com/gone@v2.0.0\n", libFiles("b", "fun b() = 1"))
        app(tmp.resolve("app2"), "dependencies:\n  - module: example.com/b@v1.0.0\n")
        val m2 = layoutError(tmp.resolve("app2"), p.env)
        assertTrue(m2.startsWith("cannot fetch the dependency example.com/gone@v2.0.0: ") && m2.endsWith("(required by example.com/b@v1.0.0)"), m2)
    }

    @Test
    fun `a module whose go mod names another module path is an error`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        p.publish("example.com/liar", "v1.0.0", goModOf("example.com/liar"), null, libFiles("liar", "fun f() = 1"))
        // the zip of example.com/other holds a go.mod that says example.com/liar: go refuses it itself; the message reaches the user either way
        p.publish("example.com/other", "v1.0.0", goModOf("example.com/liar"), null, libFiles("other", "fun f() = 1"))
        app(tmp.resolve("app"), "dependencies:\n  - module: example.com/other@v1.0.0\n")
        assertTrue(layoutError(tmp.resolve("app"), p.env).contains("example.com/other@v1.0.0"))
    }

    // ---- go.mod of the project

    @Test
    fun `the Go modules that a library requires are added to go mod, once`(@TempDir tmp: Path) {
        val libMod = goModOf("example.com/greet", "github.com/CaspianVahagn/gokotlin/rt v0.5.0", "example.com/dep v1.2.0", "example.com/lower v1.0.0", "example.com/ind v1.0.0 // indirect", "example.com/has v1.5.0")
        project(tmp.resolve("lib"), "example.com/greet", null, greeter, goMod = libMod)
        project(tmp.resolve("lib2"), "example.com/more", null, libFiles("more", "fun m() = 1"), goMod = goModOf("example.com/more", "example.com/dep v1.3.0", "example.com/lower v1.0.0", "example.com/greet v0.0.1"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n  - path: ../lib2\n")
        Files.writeString(tmp.resolve("app/go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire (\n\texample.com/has v1.6.0\n\texample.com/lower v1.1.0\n)\n")
        val layout = ProjectLayout.load(tmp.resolve("app"))
        val added = Dependencies.syncGoMod(layout.root, layout.libraries, System.getenv())
        assertEquals(Dependencies.GoModSync(listOf("example.com/dep@v1.3.0"), listOf("example.com/ind@v1.0.0")), added,
            "highest of the libraries, their indirect requirements too (P-238); rt, the project's higher versions and the libraries themselves are left alone")
        val mod = Files.readString(tmp.resolve("app/go.mod"))
        assertTrue(Regex("""\texample\.com/dep v1\.3\.0\n""").containsMatchIn(mod), mod)
        assertTrue(mod.contains("\texample.com/ind v1.0.0 // indirect\n"), "an indirect requirement of every library that lists it stays indirect: $mod")
        assertTrue(mod.contains("example.com/has v1.6.0") && mod.contains("example.com/lower v1.1.0"), mod)
        assertFalse(mod.contains("gokotlin/rt") || mod.contains("example.com/greet"), mod)
        assertEquals(0, GoModDownload.run(tmp.resolve("app"), System.getenv(), "go", "mod", "edit", "-json").first, "go.mod stays valid: $mod")
        assertEquals(Dependencies.GoModSync(emptyList(), emptyList()), Dependencies.syncGoMod(layout.root, layout.libraries, System.getenv()), "a second run writes nothing")
        assertEquals(mod, Files.readString(tmp.resolve("app/go.mod")))
    }

    @Test
    fun `P-238 an indirect requirement is direct when one library lists it so, and a raised version keeps the project's comment`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter, goMod = goModOf("example.com/greet", "example.com/both v1.0.0 // indirect", "example.com/up v1.4.0 // indirect", "example.com/new v0.2.0 // indirect"))
        project(tmp.resolve("lib2"), "example.com/more", null, libFiles("more", "fun m() = 1"), goMod = goModOf("example.com/more", "example.com/both v1.1.0", "example.com/new v0.1.0 // indirect"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n  - path: ../lib2\n")
        Files.writeString(tmp.resolve("app/go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire example.com/up v1.2.0 // indirect") // no newline at the end
        val layout = ProjectLayout.load(tmp.resolve("app"))
        assertEquals(Dependencies.GoModSync(listOf("example.com/both@v1.1.0"), listOf("example.com/new@v0.2.0", "example.com/up@v1.4.0")), Dependencies.syncGoMod(layout.root, layout.libraries, System.getenv()))
        val mod = Files.readString(tmp.resolve("app/go.mod"))
        assertTrue(Regex("""example\.com/both v1\.1\.0\n""").containsMatchIn(mod), "direct in one library: direct, the highest version: $mod")
        assertTrue(mod.contains("example.com/up v1.4.0 // indirect"), "raised in place: $mod")
        assertTrue(mod.contains("\texample.com/new v0.2.0 // indirect\n"), mod)
        assertEquals(1, Regex("example\\.com/up ").findAll(mod).count(), mod)
        val parsed = Dependencies.requirements(mod).associate { (m, v, i) -> m to (v to i) }
        assertEquals(mapOf("example.com/both" to ("v1.1.0" to false), "example.com/up" to ("v1.4.0" to true), "example.com/new" to ("v0.2.0" to true)), parsed)
        assertEquals(0, GoModDownload.run(tmp.resolve("app"), System.getenv(), "go", "mod", "edit", "-json").first, "go.mod stays valid: $mod")
    }

    @Test
    fun `P-238 go sum is complete when it has the go mod and the code checksum of each module at the required version or a higher code one`() {
        val mod = goModOf("example.com/app", "example.com/a v1.2.0", "example.com/b v0.1.0 // indirect")
        val full = "example.com/a v1.2.0 h1:x=\nexample.com/a v1.2.0/go.mod h1:y=\nexample.com/b v0.1.0 h1:x=\nexample.com/b v0.1.0/go.mod h1:y=\n"
        val modules = listOf("example.com/a", "example.com/b")
        assertTrue(Dependencies.sumsComplete(mod, full, modules))
        assertFalse(Dependencies.sumsComplete(mod, "", modules), "no go.sum")
        assertFalse(Dependencies.sumsComplete(mod, full.lines().filter { !it.startsWith("example.com/b v0.1.0/go.mod") }.joinToString("\n"), modules), "a go.mod checksum missing")
        assertFalse(Dependencies.sumsComplete(mod, full.lines().filter { !it.startsWith("example.com/a v1.2.0 h1") }.joinToString("\n"), modules), "a code checksum missing")
        assertFalse(Dependencies.sumsComplete(mod, full.replace("example.com/a v1.2.0 h1", "example.com/a v1.1.0 h1"), modules), "only an older code checksum")
        assertTrue(Dependencies.sumsComplete(mod, full.replace("example.com/a v1.2.0 h1", "example.com/a v1.10.0 h1"), modules), "the build list selects a higher version: its code")
        assertFalse(Dependencies.sumsComplete(mod, full, modules + "example.com/c"), "a module that go.mod does not require")
        assertTrue(Dependencies.sumsComplete(mod, "", emptyList()))
    }

    @Test
    fun `a replaced module of the project is left alone`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter, goMod = goModOf("example.com/greet", "example.com/dep v1.2.0"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        Files.writeString(tmp.resolve("app/go.mod"), "module example.com/app\n\ngo 1.26\n\nreplace example.com/dep => ../dep\n")
        val layout = ProjectLayout.load(tmp.resolve("app"))
        assertEquals(Dependencies.GoModSync(emptyList(), emptyList()), Dependencies.syncGoMod(layout.root, layout.libraries, System.getenv()))
        assertFalse(Files.readString(tmp.resolve("app/go.mod")).contains("require"))
    }

    // ---- P-179 (GK-041): go.mod and go.sum complete for a plain `go build`

    private val rtModule = "github.com/CaspianVahagn/gokotlin/rt"
    private val rtDir: Path = bindDir.toAbsolutePath().resolveSibling("rt").normalize()

    /** Plain Go modules on the proxy: `example.com/mid` (its API names only strings) imports `example.com/leaf`, so leaf is an indirect requirement of whoever imports mid. */
    private fun publishMidAndLeaf(p: Proxy) {
        p.publish("example.com/leaf", "v1.0.0", goModOf("example.com/leaf"), null, mapOf("leaf.go" to "package leaf\n\nimport \"strings\"\n\nfunc Up(s string) string { return strings.ToUpper(s) }\n"))
        p.publish("example.com/mid", "v1.0.0", goModOf("example.com/mid", "example.com/leaf v1.0.0"), null, mapOf("mid.go" to "package mid\n\nimport \"example.com/leaf\"\n\nfunc Shout(s string) string { return leaf.Up(s) + \"!\" }\n"))
    }

    /** A `gokt-bind` built with the environment of the machine (its own module, `golang.org/x/tools`, is not on the test's proxy), for builds that bind through the proxy. */
    private fun prebuiltBind(tmp: Path): Map<String, String> {
        val out = tmp.resolve("gokt-bind").toAbsolutePath()
        val r = GoModDownload.run(bindDir, System.getenv(), "go", "build", "-o", out.toString(), ".")
        assertEquals(0, r.first, r.second)
        return mapOf("GOKT_BIND" to out.toString())
    }

    /** `go` [args] in [dir] as a user runs it: `-mod=readonly` (Go's default), no proxy, so nothing can be fetched or written. */
    private fun plainGo(dir: Path, p: Proxy, vararg args: String) = GoModDownload.run(dir, p.env + mapOf("GOFLAGS" to "-mod=readonly", "GOPROXY" to "off"), "go", *args)

    @Test
    fun `go build of the program works right after gokt build when a library requires a Go module with indirect requirements`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        publishMidAndLeaf(p)
        project(tmp.resolve("lib"), "example.com/loud", null, libFiles("loud", "import go.example.com.mid.shout\n\nfun loud(s: String): String = shout(s)"),
            goMod = goModOf("example.com/loud", "$rtModule v0.0.0", "example.com/mid v1.0.0", "example.com/leaf v1.0.0 // indirect"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", main = "package app\n\nimport loud.loud\n\nfun main() {\n    println(loud(\"hi\"))\n}\n")
        val appMod = "module example.com/app\n\ngo 1.26\n\nrequire $rtModule v0.0.0\n\nreplace $rtModule => $rtDir\n"
        Files.writeString(tmp.resolve("app/go.mod"), appMod)
        val env = p.env + prebuiltBind(tmp)
        val log = Captured()
        val outcome = Gokt.build(tmp.resolve("app"), log.stream, bindDir, env = env)
        assertEquals(0, outcome.exitCode, log.toString())
        assertFalse(log.toString().contains("warning"), log.toString())
        val mod = Files.readString(tmp.resolve("app/go.mod"))
        assertTrue(Regex("""example\.com/mid v1\.0\.0\n""").containsMatchIn(mod), "the library's direct requirement: $mod")
        assertTrue(mod.contains("example.com/leaf v1.0.0 // indirect"), "the indirect requirement that go build needs: $mod")
        val sum = Files.readString(tmp.resolve("app/go.sum"))
        assertTrue(sum.contains("example.com/leaf v1.0.0 h1:") && sum.contains("example.com/mid v1.0.0 h1:"), sum)

        val bin = tmp.resolve("app-bin").toString()
        val build = plainGo(tmp.resolve("app"), p, "build", "-o", bin, outcome.layout!!.goTarget)
        assertEquals(0, build.first, "go build right after gokt build, without go mod tidy:\n${build.second}")
        assertEquals("HI!\n", GoModDownload.run(tmp, emptyMap(), bin).second)
        assertEquals(0, plainGo(tmp.resolve("app"), p, "vet", "./gen/...").first)

        // nothing left to complete: the next build is skipped and go.mod stays as it is
        assertTrue(Gokt.build(tmp.resolve("app"), Captured().stream, bindDir, env = env).skipped)
        assertEquals(mod, Files.readString(tmp.resolve("app/go.mod")))
        val again = Captured()
        assertEquals(0, Gokt.build(tmp.resolve("app"), again.stream, bindDir, env = env, noCache = true).exitCode, again.toString())
        assertFalse(again.toString().contains("go.mod now"), "a complete go.mod is not written again: $again")
        assertEquals(mod, Files.readString(tmp.resolve("app/go.mod")))
    }

    /** A project whose `gen/` imports example.com/mid (code) and example.com/check (a test only), its go.mod requires mid alone. */
    private fun genOnly(dir: Path): Path {
        write(dir.resolve("go.mod"), goModOf("example.com/gen", "example.com/mid v1.0.0"))
        write(dir.resolve("gen/x/x.go"), "package x\n\nimport \"example.com/mid\"\n\nfunc X() string { return mid.Shout(\"x\") }\n")
        write(dir.resolve("gen/x/x_test.go"), "package x\n\nimport (\n\t\"testing\"\n\n\t\"example.com/check\"\n)\n\nfunc TestX(t *testing.T) { check.That(t, X() == \"X!\") }\n")
        return dir
    }

    @Test
    fun `the completion follows the packages of gen, the test imports only for a test build`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        publishMidAndLeaf(p)
        p.publish("example.com/check", "v1.0.0", goModOf("example.com/check"), null, mapOf("check.go" to "package check\n\nimport \"testing\"\n\nfunc That(t *testing.T, ok bool) {\n\tif !ok {\n\t\tt.Fatal(\"not ok\")\n\t}\n}\n"))
        val dir = genOnly(tmp.resolve("p"))
        assertEquals(null, Dependencies.completeGoMod(dir, p.env, tests = false, tags = emptyList()))
        val built = Files.readString(dir.resolve("go.mod"))
        assertTrue(built.contains("example.com/leaf v1.0.0 // indirect"), "mid needs leaf: $built")
        assertFalse(built.contains("example.com/check"), "a build without tests does not look at the _test.go files: $built")
        assertEquals(0, plainGo(dir, p, "build", "./gen/...").first)

        assertEquals(null, Dependencies.completeGoMod(dir, p.env, tests = true, tags = emptyList()))
        val tested = Files.readString(dir.resolve("go.mod"))
        assertTrue(tested.contains("example.com/check v1.0.0"), "a test build completes the test imports: $tested")
        val t = plainGo(dir, p, "test", "./gen/...")
        assertEquals(0, t.first, t.second)
        assertEquals(null, Dependencies.completeGoMod(dir, p.env, tests = true, tags = emptyList()))
        assertEquals(tested, Files.readString(dir.resolve("go.mod")), "complete already: nothing written")
    }

    @Test
    fun `offline, a module that is not in the module cache is a warning that says so`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        val dir = genOnly(tmp.resolve("p"))
        val problem = Dependencies.completeGoMod(dir, p.env + ("GOPROXY" to "off"), tests = false, tags = emptyList())
        assertTrue(problem != null && problem.startsWith("go.mod and go.sum could not be completed") && problem.contains("GOPROXY=off") && problem.contains("offline: the modules must be in the Go module cache"), problem)
        assertEquals(null, Dependencies.completeGoMod(tmp.resolve("empty").also { Files.createDirectories(it) }, p.env, tests = false, tags = emptyList()), "no gen/: nothing to complete")
    }

    // ---- P-238 (GK-059, GK-080): a consumer's first build

    /** `example.com/ink` v1.0.0 and v1.1.0 (adds `Style.Bold`); `example.com/pen` v1.0.0 returns an ink `Style` and requires ink v1.0.0 only. */
    private fun publishPenAndInk(p: Proxy) {
        p.publish("example.com/ink", "v1.0.0", goModOf("example.com/ink"), null, mapOf("ink.go" to "package ink\n\ntype Style struct{ S string }\n\nfunc New(s string) Style { return Style{s} }\n"))
        p.publish("example.com/ink", "v1.1.0", goModOf("example.com/ink"), null, mapOf("ink.go" to "package ink\n\nimport \"strings\"\n\ntype Style struct{ S string }\n\nfunc New(s string) Style { return Style{s} }\n\nfunc (s Style) Bold() string { return strings.ToUpper(s.S) }\n"))
        p.publish("example.com/pen", "v1.0.0", goModOf("example.com/pen", "example.com/ink v1.0.0"), null, mapOf("pen.go" to "package pen\n\nimport \"example.com/ink\"\n\nfunc Style(s string) ink.Style { return ink.New(s) }\n"))
    }

    /**
     * A library that imports pen and calls `bold()`, which only ink v1.1.0 has: its go.mod pins ink v1.1.0 as an indirect requirement (as `go get` leaves it, GK-059). The consumer is
     * fresh: its go.mod requires rt alone, no go.sum, and it has a Kotlin test (P-173: the build resolves the Go names of the tests before it binds).
     */
    private fun penConsumer(tmp: Path): Path {
        project(tmp.resolve("lib"), "example.com/loud", null, libFiles("loud", "import go.example.com.pen.style\n\nfun loud(s: String): String = style(s).bold() + \"!\""),
            goMod = goModOf("example.com/loud", "$rtModule v0.0.0", "example.com/pen v1.0.0", "example.com/ink v1.1.0 // indirect"))
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n", main = "package app\n\nimport loud.loud\n\nfun main() {\n    println(loud(\"hi\"))\n}\n",
            files = mapOf("src/test/kotlin/app/MainTest.kt" to "package app\n\nimport go.strings.toUpper\n\nfun upper(s: String): String = toUpper(s)\n"))
        Files.writeString(tmp.resolve("app/go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire $rtModule v0.0.0\n\nreplace $rtModule => $rtDir\n")
        return tmp.resolve("app")
    }

    /** A `go` on PATH that logs its arguments to [log], one line per call, and runs the real one. */
    private fun loggingGo(tmp: Path, log: Path, env: Map<String, String>): Map<String, String> {
        val real = System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator).filter { it.isNotBlank() }.map { java.io.File(it, "go") }.firstOrNull { it.isFile && it.canExecute() }?.path ?: "go"
        org.junit.jupiter.api.Assumptions.assumeTrue(real.contains('/') && !System.getProperty("os.name").startsWith("Windows"), "a shell wrapper around go")
        val bin = Files.createDirectories(tmp.resolve("logging-bin"))
        write(bin.resolve("go"), "#!/bin/sh\nprintf '%s\\n' \"\$*\" >> '$log'\nexec '$real' \"\$@\"\n").toFile().setExecutable(true)
        return env + mapOf("PATH" to bin.toString() + java.io.File.pathSeparator + env["PATH"].orEmpty())
    }

    private fun calls(log: Path): List<String> = if (Files.exists(log)) Files.readAllLines(log).filter { it.isNotBlank() } else emptyList()

    @Test
    fun `P-238 a fresh consumer builds on the first try, with the library's indirect versions and the checksums before binding`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        publishPenAndInk(p)
        val app = penConsumer(tmp)
        val log = tmp.resolve("go-calls.txt")
        // GK-080's container: a GOFLAGS without -mod, so a go list that loads packages is -mod=readonly and needs go.sum
        val env = loggingGo(tmp, log, p.env + prebuiltBind(tmp) + ("GOFLAGS" to "-buildvcs=false"))
        val first = Captured()
        val outcome = Gokt.build(app, first.stream, bindDir, env = env)
        assertEquals(0, outcome.exitCode, first.toString())
        assertTrue(first.toString().contains("gokt: go.mod now requires example.com/pen@v1.0.0 (needed by the dependencies) and 1 module that they require indirectly\n"), first.toString())
        assertFalse(first.toString().contains("warning") || first.toString().contains("error"), first.toString())
        val mod = Files.readString(app.resolve("go.mod"))
        assertTrue(Regex("""example\.com/pen v1\.0\.0\n""").containsMatchIn(mod), mod)
        assertTrue(mod.contains("example.com/ink v1.1.0 // indirect"), "the library's version of ink, not the v1.0.0 that pen asks for: $mod")
        val sum = Files.readString(app.resolve("go.sum"))
        assertTrue(sum.contains("example.com/ink v1.1.0 h1:") && sum.contains("example.com/pen v1.0.0 h1:") && sum.contains("example.com/pen v1.0.0/go.mod h1:"), sum)
        val cold = calls(log)
        val download = cold.indexOfFirst { it.startsWith("mod download") }
        assertEquals(listOf("mod download example.com/ink example.com/pen"), cold.filter { it.startsWith("mod download") }, cold.joinToString("\n"))
        assertTrue(download < cold.indexOfFirst { it.startsWith("list") }, "the checksums come before the first go list of the name resolution and the binder:\n" + cold.joinToString("\n"))
        val bin = tmp.resolve("app-bin").toString()
        val build = plainGo(app, p, "build", "-o", bin, outcome.layout!!.goTarget)
        assertEquals(0, build.first, build.second)
        assertEquals("HI!\n", GoModDownload.run(tmp, emptyMap(), bin).second)

        // warm, with complete files: no go mod command, the files stay as they are
        Files.deleteIfExists(log)
        val warm = Captured()
        assertEquals(0, Gokt.build(app, warm.stream, bindDir, env = env, noCache = true).exitCode, warm.toString())
        assertFalse(warm.toString().contains("go.mod now") || warm.toString().contains("go.sum now"), warm.toString())
        assertEquals(emptyList<String>(), calls(log).filter { it.startsWith("mod ") }, calls(log).joinToString("\n"))
        assertEquals(mod, Files.readString(app.resolve("go.mod")))
        assertEquals(sum, Files.readString(app.resolve("go.sum")))

        // a clone without go.sum: the checksums are downloaded again, before binding
        Files.delete(app.resolve("go.sum"))
        Files.deleteIfExists(log)
        val clone = Captured()
        assertEquals(0, Gokt.build(app, clone.stream, bindDir, env = env, noCache = true).exitCode, clone.toString())
        assertTrue(clone.toString().contains("gokt: go.sum now lists the checksums of the dependencies' Go modules"), clone.toString())
        assertEquals(1, calls(log).count { it.startsWith("mod download") }, calls(log).joinToString("\n"))
        assertTrue(Files.readString(app.resolve("go.sum")).contains("example.com/ink v1.1.0 h1:"))
        assertEquals(mod, Files.readString(app.resolve("go.mod")))
    }

    @Test
    fun `P-238 offline with an empty module cache the build stops with one line and no Kotlin errors`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        publishPenAndInk(p)
        val app = penConsumer(tmp)
        val env = p.env + mapOf("GOPROXY" to "off", "GOFLAGS" to "-buildvcs=false")
        for (attempt in 1..2) {
            val err = Captured()
            assertEquals(1, Gokt.build(app, err.stream, bindDir, env = env).exitCode, err.toString())
            val lines = err.toString().lines().filter { it.isNotBlank() }
            assertEquals(1, lines.size, "build $attempt: one line, no binder or Kotlin errors after it:\n$err")
            assertTrue(lines[0].startsWith("gokt: go.mod and go.sum are incomplete for the dependencies: go mod download failed: module lookup disabled by GOPROXY=off"), lines[0])
            assertFalse(Files.exists(app.resolve("gen")), "nothing compiled")
        }
        assertTrue(Files.readString(app.resolve("go.mod")).contains("example.com/ink v1.1.0 // indirect"), "the requirements are written; the next build online downloads them")
    }

    // ---- builds

    @Test
    fun `a change in a path library rebuilds the project, a change nowhere does not`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/greet", null, greeter)
        app(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val first = Captured()
        assertEquals(0, Gokt.build(tmp.resolve("app"), first.stream, bindDir).exitCode, first.toString())
        assertTrue(Files.readString(tmp.resolve("app/gen/greet/Greet.go")).contains("\"hello \""))

        val again = Captured()
        val skipped = Gokt.build(tmp.resolve("app"), again.stream, bindDir)
        assertTrue(skipped.skipped, "nothing changed: $again")

        write(tmp.resolve("lib/src/main/kotlin/greet/Greet.kt"), Files.readString(tmp.resolve("lib/src/main/kotlin/greet/Greet.kt")).replace("\"hello \"", "\"goodbye \""))
        val third = Captured()
        val rebuilt = Gokt.build(tmp.resolve("app"), third.stream, bindDir)
        assertEquals(0, rebuilt.exitCode, third.toString())
        assertFalse(rebuilt.skipped, "a change in the library rebuilds the project")
        assertTrue(Files.readString(tmp.resolve("app/gen/greet/Greet.go")).contains("\"goodbye \""))
    }

    // ---- P-175 (GK-039): `@GoEmbed` of a library resolves against the library's resources

    private val store = mapOf("src/main/kotlin/store/Store.kt" to "package store\n\nimport go.embed.FS\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"migrations\")\nval migrations: FS = embedded()\n\nfun first(): String = migrations.readFile(\"migrations/001.sql\").decodeToString()\n")
    private val storeResources = mapOf("src/main/resources/migrations/001.sql" to "create table a;\n", "src/main/resources/migrations/002.sql" to "create table b;\n")

    /** An app with its own `migrations` (the same pattern as the library's, other files) and a use of the library. */
    private fun storeApp(dir: Path, yaml: String) = app(dir, yaml, main = "package app\n\nimport go.embed.FS\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\nimport store.first\n\n@GoEmbed(\"migrations\")\nval own: FS = embedded()\n\nfun main() {\n    println(first())\n}\n",
        files = mapOf("src/main/resources/migrations/app.sql" to "app\n"))

    private fun files(dir: Path): List<String> = Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) && !it.toString().endsWith(".go") }.map { dir.relativize(it).toString().replace('\\', '/') }.sorted().toList() }

    @Test
    fun `a library's GoEmbed resolves against the library's resources and its files go next to its package, the project's against its own`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/store", null, store + storeResources)
        storeApp(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val log = Captured()
        assertEquals(0, Gokt.build(tmp.resolve("app"), log.stream, bindDir).exitCode, log.toString())
        assertEquals(listOf("migrations/001.sql", "migrations/002.sql"), files(tmp.resolve("app/gen/store")), "the library's files, below its package directory")
        assertEquals("create table a;\n", Files.readString(tmp.resolve("app/gen/store/migrations/001.sql")))
        assertEquals(listOf("migrations/app.sql"), files(tmp.resolve("app/gen/cmd/app")), "the project's own files, unchanged by the library")
        assertTrue(Files.readString(tmp.resolve("app/gen/store/Store.go")).contains("//go:embed migrations"))

        assertTrue(Gokt.build(tmp.resolve("app"), Captured().stream, bindDir).skipped, "nothing changed")
        write(tmp.resolve("lib/src/main/resources/migrations/003.sql"), "create table c;\n")
        val again = Captured()
        val rebuilt = Gokt.build(tmp.resolve("app"), again.stream, bindDir)
        assertEquals(0, rebuilt.exitCode, again.toString())
        assertFalse(rebuilt.skipped, "a new resource of the library rebuilds the project")
        assertEquals(listOf("migrations/001.sql", "migrations/002.sql", "migrations/003.sql"), files(tmp.resolve("app/gen/store")))
        Files.delete(tmp.resolve("lib/src/main/resources/migrations/003.sql"))
        assertFalse(Gokt.build(tmp.resolve("app"), Captured().stream, bindDir).skipped, "a removed resource of the library rebuilds the project")
        assertEquals(listOf("migrations/001.sql", "migrations/002.sql"), files(tmp.resolve("app/gen/store")), "a removed resource does not stay behind")
    }

    @Test
    fun `a module library's resources come from the module and go next to its package`(@TempDir tmp: Path) {
        // String embeds: no `go.embed` import, so nothing is bound and the offline proxy of the test needs no Go module of gokt-bind
        val p = proxy(tmp)
        val text = mapOf("src/main/kotlin/store/Store.kt" to "package store\n\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"migrations/001.sql\")\nval a: String = embedded()\n\n@GoEmbed(\"migrations/002.sql\")\nval b: String = embedded()\n\nfun first(): String = a + b\n")
        p.publish("example.com/store", "v1.0.0", goModOf("example.com/store"), null, text + storeResources)
        app(tmp.resolve("app"), "dependencies:\n  - module: example.com/store@v1.0.0\n", main = "package app\n\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\nimport store.first\n\n@GoEmbed(\"migrations/app.sql\")\nval own: String = embedded()\n\nfun main() {\n    println(first() + own)\n}\n",
            files = mapOf("src/main/resources/migrations/app.sql" to "app\n"))
        val log = Captured()
        assertEquals(0, Gokt.build(tmp.resolve("app"), log.stream, bindDir, noCache = true, env = p.env).exitCode, log.toString())
        assertEquals(listOf("migrations/001.sql", "migrations/002.sql"), files(tmp.resolve("app/gen/store")))
        assertEquals("create table b;\n", Files.readString(tmp.resolve("app/gen/store/migrations/002.sql")))
        assertEquals(listOf("migrations/app.sql"), files(tmp.resolve("app/gen/cmd/app")))
    }

    @Test
    fun `a library's GoEmbed that matches nothing in the library names the dependency, not the project's resources`(@TempDir tmp: Path) {
        project(tmp.resolve("lib"), "example.com/store", null, store)
        storeApp(tmp.resolve("app"), "dependencies:\n  - path: ../lib\n")
        val log = Captured()
        assertEquals(1, Gokt.build(tmp.resolve("app"), log.stream, bindDir, noCache = true).exitCode, log.toString())
        assertTrue(Regex("""Store\.kt:8:1: error: @GoEmbed pattern 'migrations' matches no files: the dependency path: \.\./lib has no src/main/resources directory""").containsMatchIn(log.toString()), log.toString())

        write(tmp.resolve("lib/src/main/resources/other/x.sql"), "x\n")
        val again = Captured()
        assertEquals(1, Gokt.build(tmp.resolve("app"), again.stream, bindDir, noCache = true).exitCode, again.toString())
        assertTrue(again.toString().contains("@GoEmbed pattern 'migrations' matches no files: nothing below src/main/resources of the dependency path: ../lib matches"), again.toString())
    }

    @Test
    fun `the build digest follows the dependencies, the resolved versions of modules and the dependency list`(@TempDir tmp: Path) {
        val p = proxy(tmp)
        p.publish("example.com/greet", "v1.0.0", goModOf("example.com/greet"), null, greeter)
        p.publish("example.com/greet", "v1.1.0", goModOf("example.com/greet"), null, greeter)
        fun digest(yaml: String): BuildDigest {
            app(tmp.resolve("app"), yaml)
            return BuildDigest.compute(ProjectLayout.load(tmp.resolve("app"), env = p.env), debug = false, bindTransitive = true, toolchain = "t", env = p.env, goVersion = { "go" })
        }
        val none = digest("source: src/main/kotlin\n")
        val v10 = digest("dependencies:\n  - module: example.com/greet@v1.0.0\n")
        val v11 = digest("dependencies:\n  - module: example.com/greet@v1.1.0\n")
        assertNotEquals(none.parts.getValue("dependencies"), v10.parts.getValue("dependencies"))
        assertNotEquals(v10.parts.getValue("dependencies"), v11.parts.getValue("dependencies"), "the resolved version changes the digest")
        assertEquals(v10.value, digest("dependencies:\n  - module: example.com/greet@v1.0.0\n").value, "same inputs, same digest")
    }

    @Test
    fun `a project without dependencies has none and writes no source roots`(@TempDir tmp: Path) {
        app(tmp.resolve("app"), "source: src/main/kotlin\n", main = "package app\n\nfun main() {\n    println(1)\n}\n")
        val layout = ProjectLayout.load(tmp.resolve("app"))
        assertTrue(layout.libraries.isEmpty() && layout.librarySources.isEmpty() && layout.libraryOf.isEmpty())
        assertEquals(layout.sources, layout.appSources)
        Dependencies.writeSourceRoots(layout)
        assertFalse(Files.exists(tmp.resolve("app/build/gokt/dependencies.txt")))
    }

    // ---- versions

    @Test
    fun `versions compare as Go compares them`() {
        val order = listOf("v0.9.9", "v1.0.0-alpha", "v1.0.0-alpha.1", "v1.0.0-alpha.beta", "v1.0.0-beta", "v1.0.0-beta.2", "v1.0.0-beta.11", "v1.0.0-rc.1", "v1.0.0", "v1.2.0", "v1.10.0", "v2.0.0")
        for (i in order.indices) for (j in order.indices) {
            assertEquals(i.compareTo(j), Dependencies.compareVersions(order[i], order[j]).coerceIn(-1, 1), "${order[i]} vs ${order[j]}")
        }
        assertEquals(0, Dependencies.compareVersions("v1.0.0+meta", "v1.0.0"))
    }
}
