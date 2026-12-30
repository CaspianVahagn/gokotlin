package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeMap

/**
 * P-198e (ADR-0045 B'): a program build whose library is compiled alone once per key of the library cache and copied into `gen/` ([LibraryBuild], [LibraryCache],
 * [Relocate]). A hit runs no library compile; each part of the key is a miss; a cached and an uncached `gen/` are byte-identical; two programs of a workspace share one
 * entry; the copied Go vets and runs.
 */
class LibraryBuildTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    private fun write(file: Path, text: String): Path = file.also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private val libText = """
        package lib

        import go.strings.toUpper

        data class Point(val x: Int, val y: Int)

        private val defaultGreeting = "hello"

        fun greet(name: String, greeting: String = defaultGreeting): String = toUpper(greeting) + ", " + name

        internal fun secret(): Int = 42

        fun open(): Int = secret()
    """.trimIndent() + "\n"

    private val utilText = "package lib.util\n\nimport lib.greet\n\nfun twiceGreet(n: String): String = greet(n) + greet(n)\n"

    private val appText = """
        package app

        import lib.*
        import lib.util.twiceGreet

        fun main() {
            println(greet("x"))
            println(twiceGreet("y") + open())
        }
    """.trimIndent() + "\n"

    /** The same program that also uses a library data class as a map key: one more demand (key struct). */
    private val appKeyText = appText.replace("    println(greet(\"x\"))\n", "    println(greet(\"x\"))\n    println(mapOf(Point(1, 2) to \"p\")[Point(1, 2)])\n")

    private class Workspace(val root: Path) {
        val cache: Path = root.resolve("build/gokt/cache")
        val lib: Path = root.resolve("lib")
    }

    private fun workspace(dir: Path): Workspace {
        val w = Workspace(dir)
        write(w.lib.resolve("go.mod"), "module example.com/lib\n\ngo 1.26\n")
        write(w.lib.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(w.lib.resolve("src/main/kotlin/lib/Lib.kt"), libText)
        write(w.lib.resolve("src/main/kotlin/lib/util/Util.kt"), utilText)
        write(w.lib.resolve("src/main/resources/notes.txt"), "a resource\n")
        return w
    }

    private fun program(w: Workspace, name: String, module: String, text: String = appText): Path {
        val root = w.root.resolve(name)
        write(root.resolve("src/main/kotlin/app/Main.kt"), text)
        write(root.resolve("go.mod"), "module $module\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        return root
    }

    private fun libSources(w: Workspace): List<Path> = Files.walk(w.lib.resolve("src/main/kotlin")).use { s -> s.filter { it.toString().endsWith(".kt") }.toList() }.sorted()

    private val stubsByCase = HashMap<String, List<Path>>()

    /** Real stubs (the native gokt's) of the library and of [extra] sources, copied to [into] so that a test can change one. */
    private fun stubs(w: Workspace, into: Path, extra: List<Path> = emptyList()): List<Path> {
        val bound = stubsByCase.getOrPut(into.toString()) { NativeStubs(repo.resolve("build/test-bindings")).stubsFor("p198e-library-build", libSources(w) + extra) }
        val base = bound.first().let { p -> generateSequence(p.parent) { it.parent }.first { it.fileName.toString() == "p198e-library-build" } }
        return bound.map { f -> into.resolve(base.relativize(f).toString()).also { Files.createDirectories(it.parent); Files.copy(f, it, java.nio.file.StandardCopyOption.REPLACE_EXISTING) } }
    }

    private class Build(val compiled: List<String>, val result: CompileResult)

    private fun build(
        w: Workspace, root: Path, module: String, stubs: List<Path> = emptyList(), read: Boolean = true, compiler: String = "compiler-1", tags: List<String> = emptyList(),
        lines: LinePaths = LinePaths.RELATIVE, memo: Boolean = true,
    ): Build {
        val gen = root.resolve("gen")
        val packages = { k: String -> if (k == "app") PackageTarget("$module/gen/cmd/app", "main", gen.resolve("cmd/app")) else PackageTarget("$module/gen/" + k.replace('.', '/'), Driver.goPackageName(k), gen.resolve(k.replace('.', '/'))) }
        val facts = { p: Path -> SourceFacts.of(Files.readString(p)) }
        val lib = LibraryInput("path: ../lib", w.lib, libSources(w), w.lib.resolve("src/main/resources"), w.lib.resolve("gokt.yaml"), StubClosure.of(libSources(w), stubs, facts))
        val r = LibraryBuild.compile(
            listOf(root.resolve("src/main/kotlin/app/Main.kt")), root, gen, "$module/gen", "main", packages, stubs, listOf(lib), w.cache, read, compiler, tags,
            if (memo) root.resolve("build/gokt/library-demands") else null, lines,
        )
        assertEquals(0, r.result.exitCode, (r.result.diagnostics + listOfNotNull(r.result.internalError)).joinToString("\n"))
        OutputFiles.prune(gen, r.result.outputs, removeEmptyRoot = true)
        return Build(r.compiled, r.result)
    }

    /** Every file below [dir] by its path, with its bytes as text. */
    private fun tree(dir: Path): Map<String, String> =
        Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associateTo(TreeMap()) { dir.relativize(it).toString() to Files.readString(it) }

    private fun go(dir: Path, vararg args: String): String {
        val pb = ProcessBuilder("go", *args).directory(dir.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), "go ${args.joinToString(" ")}:\n$text")
        return text
    }

    @Test
    fun `P-420 the cache root is a Go module of its own, written again when missing`(@TempDir dir: Path) {
        val w = workspace(dir)
        val st = stubs(w, dir.resolve("stubs"))
        val app = program(w, "app", "example.com/app")
        build(w, app, "example.com/app", st)
        val mod = w.cache.resolve("go.mod")
        assertEquals("module gokt-cache.invalid\n\ngo 1.26\n", Files.readString(mod))
        // a cache of 0.14.0 has no marker: a build that only hits the cache writes it
        Files.delete(mod)
        assertEquals(emptyList<String>(), build(w, app, "example.com/app", st).compiled)
        assertTrue(Files.isRegularFile(mod))
        // the project's own package patterns stop at the cache; go.mod keeps the `rt` of the checkout, without it Go asks the proxy for the newest one (P-838)
        val pkgs = go(app, "list", "./...")
        assertTrue(pkgs.lines().none { "cache" in it }, pkgs)
    }

    @Test
    fun `a hit skips the library compile, and the copied Go vets and runs`(@TempDir dir: Path) {
        val w = workspace(dir)
        val st = stubs(w, dir.resolve("stubs"))
        val app = program(w, "app", "example.com/app")
        val first = build(w, app, "example.com/app", st)
        // the first build of a program with a demand: the library with the empty demand (no memo), then with the program's
        assertEquals(listOf("path: ../lib", "path: ../lib"), first.compiled)
        val again = build(w, app, "example.com/app", st)
        assertEquals(emptyList<String>(), again.compiled, "a hit runs no library compile")
        val gen = tree(app.resolve("gen"))
        assertTrue("lib/Lib.go" in gen && "lib/util/Util.go" in gen && "cmd/app/Main.go" in gen, gen.keys.toString())
        val libGo = gen.getValue("lib/util/Util.go")
        assertTrue("\"example.com/app/gen/lib\"" in libGo, libGo) // the import prefix of the program
        assertTrue("//line ../../../../lib/src/main/kotlin/lib/util/Util.kt:" !in libGo, "the library lies outside the program's root: absolute //line paths, as under A")
        assertTrue("//line ${w.lib.resolve("src/main/kotlin/lib/util/Util.kt")}:" in libGo, libGo)
        assertTrue(Driver.LIBRARY_IMPORT_PREFIX !in gen.values.joinToString("") && Driver.LIBRARY_LINE_BASE !in gen.values.joinToString(""), "no placeholder is left")
        assertEquals("internal lib GreetDefaultGreeting\ninternal lib Secret\n", gen.getValue(Driver.MARKS_FILE).lines().drop(1).joinToString("\n"), "the library's marks are the program's")
        go(app, "vet", "./gen/...")
        assertEquals("HELLO, x\nHELLO, yHELLO, y42\n", go(app, "run", "./gen/cmd/app"))
    }

    @Test
    fun `cached and uncached gen are byte-identical, also against the first build`(@TempDir dir: Path) {
        val w = workspace(dir)
        val st = stubs(w, dir.resolve("stubs"))
        val app = program(w, "app", "example.com/app")
        build(w, app, "example.com/app", st)
        val miss = tree(app.resolve("gen"))
        val hit = build(w, app, "example.com/app", st)
        assertEquals(emptyList<String>(), hit.compiled)
        assertEquals(miss, tree(app.resolve("gen")))
        app.resolve("gen").toFile().deleteRecursively()
        val uncached = build(w, app, "example.com/app", st, read = false)
        assertEquals(listOf("path: ../lib"), uncached.compiled, "--no-cache compiles the library (the demand of the last build is known)")
        assertEquals(miss, tree(app.resolve("gen")))
        // without a memo either: the same bytes, one more round
        app.resolve("gen").toFile().deleteRecursively()
        val fresh = build(w, app, "example.com/app", st, read = false, memo = false)
        assertEquals(listOf("path: ../lib", "path: ../lib"), fresh.compiled)
        assertEquals(miss, tree(app.resolve("gen")))
        // and a hit after the uncached builds replaced the entry
        app.resolve("gen").toFile().deleteRecursively()
        assertEquals(emptyList<String>(), build(w, app, "example.com/app", st).compiled)
        assertEquals(miss, tree(app.resolve("gen")))
    }

    @Test
    fun `two programs of one workspace share one entry`(@TempDir dir: Path) {
        val w = workspace(dir)
        val st = stubs(w, dir.resolve("stubs"))
        val one = program(w, "one", "example.com/one")
        val two = program(w, "two", "two") // a module path without a dot: the library's imports are grouped with the standard library's, as under A
        build(w, one, "example.com/one", st)
        val second = build(w, two, "two", st, memo = false)
        // no memo: the empty demand's entry was made by the first program's first round, the program's demand is the first program's
        assertEquals(emptyList<String>(), second.compiled, "the second program finds both entries of the first")
        val entries = Files.list(w.cache.resolve("libs")).use { s -> s.filter { Files.isRegularFile(it.resolve("manifest")) }.toList() }
        assertEquals(2, entries.size, "one entry for the empty demand, one for the programs' demand: $entries")
        val util = Files.readString(two.resolve("gen/lib/util/Util.go"))
        assertTrue("import \"two/gen/lib\"" in util, util)
        go(two, "vet", "./gen/...")
        assertEquals("HELLO, x\nHELLO, yHELLO, y42\n", go(two, "run", "./gen/cmd/app"))
    }

    @Test
    fun `each part of the key is a miss`(@TempDir dir: Path) {
        val w = workspace(dir)
        val app = program(w, "app", "example.com/app")
        // the program binds os too: its stub is no part of the library's key
        val extra = write(dir.resolve("extra/Extra.kt"), "package extra\n\nimport go.os.getenv\n\nfun home() = getenv(\"HOME\")\n")
        val stubs = stubs(w, dir.resolve("stubs"), listOf(extra))
        val stringsStub = stubs.single { it.toString().endsWith("go/strings.kt") }
        val osStub = stubs.single { it.toString().endsWith("go/os.kt") }
        fun miss(what: String, change: () -> Unit, vararg extraArgs: Pair<String, Any>) {
            change()
            val args = extraArgs.toMap()
            val b = build(w, app, "example.com/app", stubs, compiler = args["compiler"] as String? ?: "compiler-1", tags = (args["tags"] as List<*>?)?.map { it as String } ?: emptyList(), lines = args["lines"] as LinePaths? ?: LinePaths.RELATIVE)
            assertEquals(listOf("path: ../lib"), b.compiled, "$what is a miss")
        }
        build(w, app, "example.com/app", stubs)
        assertEquals(emptyList<String>(), build(w, app, "example.com/app", stubs).compiled)
        Files.writeString(osStub, Files.readString(osStub) + "// a change only the program sees\n")
        assertEquals(emptyList<String>(), build(w, app, "example.com/app", stubs).compiled, "a stub the library does not reach is no part of its key")
        miss("a source", { Files.writeString(w.lib.resolve("src/main/kotlin/lib/Lib.kt"), libText + "\nfun more() = 1\n") })
        miss("a resource", { Files.writeString(w.lib.resolve("src/main/resources/notes.txt"), "changed\n") })
        miss("gokt.yaml", { Files.writeString(w.lib.resolve("gokt.yaml"), "source: src/main/kotlin\nprogram: x\n") })
        miss("the compiler", {}, "compiler" to "compiler-2")
        miss("a binding stub the library reaches", { Files.writeString(stringsStub, Files.readString(stringsStub) + "// another binding\n") }, "compiler" to "compiler-2")
        miss("a tag", {}, "compiler" to "compiler-2", "tags" to listOf("fast"))
        miss("the line policy", {}, "compiler" to "compiler-2", "tags" to listOf("fast"), "lines" to LinePaths.ABSOLUTE)
        Files.writeString(app.resolve("src/main/kotlin/app/Main.kt"), appKeyText)
        val demand = build(w, app, "example.com/app", stubs, compiler = "compiler-2", tags = listOf("fast"), lines = LinePaths.ABSOLUTE)
        assertEquals(listOf("path: ../lib"), demand.compiled, "a new demand set is a miss (the program's demand of the last build is the first guess)")
        assertTrue(Files.readString(app.resolve("gen/lib/Lib.go")).contains("type PointKey struct"), "the key struct of the new demand")
    }

    /** A library `top` that uses a library `base` it lists as a dependency; [topText] is its source. Returns the outcome of a build of a program using both. */
    private fun chain(dir: Path, topText: String, declared: Boolean = true, expectOk: Boolean = true, more: String = "", mainText: String? = null): Pair<LibraryBuildResult, Path> {
        val baseRoot = dir.resolve("base")
        val topRoot = dir.resolve("top")
        write(baseRoot.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        write(baseRoot.resolve("go.mod"), "module example.com/base\n\ngo 1.26\n")
        val baseSrc = write(baseRoot.resolve("src/main/kotlin/base/Base.kt"), "package base\n\ndata class Tag(val v: String)\n\nfun shout(s: String, mark: String = \"!\"): String = s + mark\n\ninternal fun hidden(): Int = 1\n" + more)
        write(topRoot.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        val topSrc = write(topRoot.resolve("src/main/kotlin/top/Top.kt"), topText)
        val app = dir.resolve("app")
        write(app.resolve("src/main/kotlin/app/Main.kt"), mainText ?: "package app\n\nimport base.Tag\nimport top.hello\n\nfun main() {\n    println(hello(\"x\"))\n    println(mapOf(Tag(\"a\") to 1)[Tag(\"a\")])\n}\n")
        write(app.resolve("go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val gen = app.resolve("gen")
        val packages = { k: String -> if (k == "app") PackageTarget("example.com/app/gen/cmd/app", "main", gen.resolve("cmd/app")) else PackageTarget("example.com/app/gen/" + k.replace('.', '/'), Driver.goPackageName(k), gen.resolve(k.replace('.', '/'))) }
        // the top library is listed first: the build order comes from the dependencies, not the list
        val libs = listOf(
            LibraryInput("path: ../top", topRoot, listOf(topSrc), null, topRoot.resolve("gokt.yaml"), emptyList(), dependsOn = if (declared) listOf("path: ../base") else emptyList()),
            LibraryInput("path: ../base", baseRoot, listOf(baseSrc), null, baseRoot.resolve("gokt.yaml"), emptyList()),
        )
        val r = LibraryBuild.compile(
            listOf(app.resolve("src/main/kotlin/app/Main.kt")), app, gen, "example.com/app/gen", "main", packages, emptyList(), libs, dir.resolve("cache"), true, "compiler-1", emptyList(),
            app.resolve("build/gokt/library-demands"), LinePaths.RELATIVE,
        )
        if (expectOk) {
            assertEquals(0, r.result.exitCode, (r.result.diagnostics + listOfNotNull(r.result.internalError)).joinToString("\n"))
            OutputFiles.prune(gen, r.result.outputs, removeEmptyRoot = true)
        }
        return r to app
    }

    @Test
    fun `a library that uses another is compiled against its header, after it`(@TempDir dir: Path) {
        val top = "package top\n\nimport base.Tag\nimport base.shout\n\nfun hello(n: String): String = shout(\"hi \" + n) + mapOf(Tag(n) to 2)[Tag(n)]\n"
        val (first, app) = chain(dir, top)
        // base with no demand, top (its demand on base is a key struct and a default helper), base with top's and the program's demand
        assertEquals("path: ../base", first.compiled.first())
        assertTrue(first.compiled.containsAll(listOf("path: ../base", "path: ../top")), first.compiled.toString())
        val base = Files.readString(app.resolve("gen/base/Base.go"))
        assertTrue("type TagKey struct" in base && "func ShoutDefaultMark" !in base, base) // the default is filled in where it is declared: no helper across a header
        assertTrue("\"example.com/app/gen/base\"" in Files.readString(app.resolve("gen/top/Top.go")))
        go(app, "vet", "./gen/...")
        assertEquals("hi x!2\n1\n", go(app, "run", "./gen/cmd/app"))
        val expected = tree(app.resolve("gen"))
        val (again, _) = chain(dir, top)
        assertEquals(emptyList<String>(), again.compiled, "both entries are hits")
        assertEquals(expected, tree(app.resolve("gen")))
    }

    @Test
    fun `P-654 a companion of a library starts where another library and the program use it as a value`(@TempDir dir: Path) {
        val more = "\ninterface Named {\n    val name: String\n}\n\n" + listOf("A", "B", "C").joinToString("") { "class $it {\n    companion object : Named {\n        init { println(\"init $it\") }\n        override val name = \"$it\"\n    }\n}\n" }
        val top = "package top\n\nimport base.*\n\nfun show(x: Named) {\n    println(\"show\")\n    println(x.name)\n}\n\nfun hello(n: String): String {\n    show(A)\n    return shout(n) + mapOf(Tag(n) to 2)[Tag(n)]\n}\n\nclass T {\n    companion object : Named {\n        init { println(\"init T\") }\n        override val name = \"T\"\n    }\n}\n"
        val main = "package app\n\nimport base.*\nimport top.*\n\nfun main() {\n    println(hello(\"x\"))\n    show(B)\n    show(T)\n    println(mapOf(Tag(\"a\") to 1)[Tag(\"a\")])\n}\n"
        val (_, app) = chain(dir, top, more = more, mainText = main)
        val base = Files.readString(app.resolve("gen/base/Base.go"))
        assertTrue("func StartACompanion()" in base && "func StartBCompanion()" in base && "StartCCompanion" !in base, base)
        go(app, "vet", "./gen/...")
        assertEquals("init A\nshow\nA\nx!2\ninit B\nshow\nB\ninit T\nshow\nT\n1\n", go(app, "run", "./gen/cmd/app"))
        val (again, _) = chain(dir, top, more = more, mainText = main)
        assertEquals(emptyList<String>(), again.compiled, "all entries are hits")
    }

    @Test
    fun `a library sees only the libraries it lists, and not their internal declarations`(@TempDir dir: Path) {
        val top = "package top\n\nimport base.shout\n\nfun hello(n: String): String = shout(n)\n"
        val (undeclared, _) = chain(dir.resolve("a"), top, declared = false, expectOk = false)
        assertEquals(1, undeclared.result.exitCode)
        assertTrue(undeclared.result.diagnostics.any { it.startsWith("path: ../top: ") && "shout" in it }, undeclared.result.diagnostics.joinToString("\n"))
        // P-397: the unresolved use of a library that exists in the build gets the line that names the fix, once, after the original diagnostics
        val hint = "path: ../top uses path: ../base (base.shout) but does not list it: add \"module: example.com/base@v0.0.0\" to the dependencies of ../top/gokt.yaml (a library lists module: entries only; the project keeps \"path: ../base\", which stands in for that module at any version)"
        assertEquals(1, undeclared.result.diagnostics.count { "does not list it" in it }, undeclared.result.diagnostics.joinToString("\n"))
        assertEquals(hint, undeclared.result.diagnostics.last())
        assertTrue(undeclared.result.diagnostics.first().startsWith("path: ../top: src/main/kotlin/top/Top.kt:3:"), undeclared.result.diagnostics.joinToString("\n"))
        val typo = chain(dir.resolve("c"), "package top\n\nfun hello(n: String): String = shoutt(n)\n", declared = false, expectOk = false).first
        assertEquals(1, typo.result.exitCode)
        assertTrue(typo.result.diagnostics.any { "Unresolved reference 'shoutt'" in it }, typo.result.diagnostics.joinToString("\n"))
        assertTrue(typo.result.diagnostics.none { "does not list it" in it }, typo.result.diagnostics.joinToString("\n"))
        val listed = chain(dir.resolve("d"), "package top\n\nfun hello(n: String): String = shoutt(n)\n", expectOk = false).first
        assertTrue(listed.result.diagnostics.none { "does not list it" in it }, listed.result.diagnostics.joinToString("\n"))
        val (internal, _) = chain(dir.resolve("b"), "package top\n\nimport base.hidden\n\nfun hello(n: String): String = n + hidden()\n", expectOk = false)
        assertEquals(1, internal.result.exitCode)
        assertTrue(internal.result.diagnostics.any { "'hidden' is internal in the dependency path: ../base" in it }, internal.result.diagnostics.joinToString("\n"))
    }

    @Test
    fun `a remembered demand the library cannot serve costs a round, not the build`(@TempDir dir: Path) {
        val w = workspace(dir)
        val st = stubs(w, dir.resolve("stubs"))
        val app = program(w, "app", "example.com/app")
        build(w, app, "example.com/app", st)
        val expected = tree(app.resolve("gen"))
        // the last build used a class (P-654: the start of a companion) that the library no longer has
        for (stale in listOf("keys=lib.Gone;erased=;inline=;defaults=;starts=", "keys=;erased=;inline=;defaults=;starts=lib.Gone")) {
            write(app.resolve("build/gokt/library-demands"), "path%3A+..%2Flib\t$stale\n")
            app.resolve("gen").toFile().deleteRecursively()
            val b = build(w, app, "example.com/app", st)
            assertEquals(listOf("path: ../lib"), b.compiled, "the stale demand's compile fails, the empty demand's and the program's entries are hits: $stale")
            assertEquals(expected, tree(app.resolve("gen")))
            assertTrue("lib.Gone" !in Files.readString(app.resolve("build/gokt/library-demands")))
        }
    }
}
