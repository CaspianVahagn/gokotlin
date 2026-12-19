package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeMap

/**
 * P-198f (ADR-0045 "Amended in P-198f"): what a library could do under A (its sources compiled with the program, [Driver.compile] `libraryFiles`) works the same through
 * the header and the library cache ([LibraryBuild]): `@file:GoBuild` files (P-126) and the "internal of a dependency" error (rule 5). Each test builds one program both ways.
 */
class LibraryParityTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    private fun write(file: Path, text: String): Path = file.also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private class Project(val dir: Path, val lib: Path, val app: Path) {
        val libSources: List<Path> get() = Files.walk(lib.resolve("src/main/kotlin")).use { s -> s.filter { it.toString().endsWith(".kt") }.toList() }.sorted()
        val appSources: List<Path> get() = Files.walk(app.resolve("src/main/kotlin")).use { s -> s.filter { it.toString().endsWith(".kt") }.toList() }.sorted()
    }

    /** A library `../lib` with [libFiles] (path below `src/main/kotlin` -> text) and a program `app` (module `example.com/app`) with [appFiles]. */
    private fun project(dir: Path, libFiles: Map<String, String>, appFiles: Map<String, String>): Project {
        val lib = dir.resolve("lib")
        write(lib.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        for ((p, t) in libFiles) write(lib.resolve("src/main/kotlin").resolve(p), t)
        val app = dir.resolve("app")
        for ((p, t) in appFiles) write(app.resolve("src/main/kotlin").resolve(p), t)
        write(app.resolve("go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        return Project(dir, lib, app)
    }

    private fun packages(gen: Path) = { k: String ->
        if (k == "app") PackageTarget("example.com/app/gen/cmd/app", "main", gen.resolve("cmd/app")) else PackageTarget("example.com/app/gen/" + k.replace('.', '/'), Driver.goPackageName(k), gen.resolve(k.replace('.', '/')))
    }

    /** A: the library's sources compiled with the program into `<app>/<out>` (the build before P-198e). */
    private fun underA(p: Project, out: String = "gen"): CompileResult {
        val gen = p.app.resolve(out)
        return Driver.compile(p.appSources + p.libSources, gen, p.app, packages = packages(gen), marksDir = gen, libraryFiles = p.libSources.associateWith { NAME })
    }

    /** B': the library compiled alone into the cache, the program against its header, the library's Go copied into `<app>/gen`. */
    private fun underB(p: Project, read: Boolean = true): LibraryBuildResult {
        val gen = p.app.resolve("gen")
        val lib = LibraryInput(NAME, p.lib, p.libSources, null, p.lib.resolve("gokt.yaml"), emptyList())
        return LibraryBuild.compile(
            p.appSources, p.app, gen, "example.com/app/gen", "main", packages(gen), emptyList(), listOf(lib), p.dir.resolve("cache"), read, "compiler-1", emptyList(),
            p.app.resolve("build/gokt/library-demands"),
        )
    }

    private fun tree(dir: Path): Map<String, String> =
        Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associateTo(TreeMap()) { dir.relativize(it).toString() to Files.readString(it) }

    private fun go(dir: Path, vararg args: String, env: Map<String, String> = emptyMap()): String {
        val pb = ProcessBuilder("go", *args).directory(dir.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        pb.environment().putAll(env)
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), "go ${args.joinToString(" ")}:\n$text")
        return text
    }

    private val greeter = mapOf(
        "greet/Greet.kt" to """
            package greet

            fun hello(name: String): String = "hello " + name

            internal fun secret(): Int = 42

            internal class Hidden(val n: Int)

            internal enum class Mode { FAST, SLOW }

            internal annotation class Marker

            class Open internal constructor(val n: Int) {
                internal val inner = n
                internal fun helper() = n
            }

            fun open(n: Int) = Open(n)
        """.trimIndent() + "\n",
    )

    @Test
    fun `a use of a dependency's internal declaration is the same error as under A, at the program's line and column`(@TempDir dir: Path) {
        val main = """
            package app

            import greet.*

            @Marker
            fun marked() = 1

            private fun count(xs: List<Hidden>): Int = xs.size

            fun main() {
                println(hello("x") + secret())
                val o = open(1)
                println(o.helper() + o.inner + Open(2).n)
                println(Mode.FAST)
                println(count(listOf()))
                val f = ::secret
                println(f())
            }
        """.trimIndent() + "\n"
        val p = project(dir, greeter, mapOf("app/Main.kt" to main))
        val a = underA(p, out = "gen-a")
        val b = underB(p).result
        assertEquals(1, a.exitCode, a.diagnostics.joinToString("\n"))
        assertEquals(1, b.exitCode, b.diagnostics.joinToString("\n"))
        val errorsA = a.diagnostics.filter { ": error: " in it }
        val errorsB = b.diagnostics.filter { ": error: " in it }
        assertTrue(errorsA.size >= 9 && errorsA.all { it.startsWith("src/main/kotlin/app/Main.kt:") && "is internal in the dependency $NAME: " in it }, errorsA.joinToString("\n"))
        assertEquals(errorsA, errorsB, "B' reports the program's uses at the program's .kt:line:col with A's text, nothing points into the cache")
        assertTrue(b.diagnostics.none { "cache" in it || "header" in it }, b.diagnostics.joinToString("\n"))
    }

    private val platform = mapOf(
        "platform/Platform.kt" to "package platform\n\nfun describe(): String = \"driver=\" + driver() + \" os=\" + osName()\n\ndata class Endpoint(val host: String, val port: Int)\n\ninternal fun level(): Int = 1\n",
        "platform/DriverFast.kt" to "@file:GoBuild(\"gokt_fast\")\n\npackage platform\n\nimport gokotlin.GoBuild\n\nfun driver(): String = \"fast\"\n\nclass Conn(val dsn: String) {\n    fun open(): String = \"fast:\" + dsn\n}\n",
        "platform/DriverSafe.kt" to "@file:GoBuild(\"!gokt_fast\")\n\npackage platform\n\nimport gokotlin.GoBuild\n\nfun driver(): String = \"safe\"\n\nclass Conn(val dsn: String) {\n    fun open(): String = \"safe:\" + dsn + \"/\" + retries()\n\n    fun retries(): Int = 3\n}\n\ninternal fun safeOnly(): Int = 2\n",
        "platform/OsWindows.kt" to "@file:GoBuild(\"windows\")\n\npackage platform\n\nimport gokotlin.GoBuild\n\nfun osName(): String = \"windows\"\n",
        "platform/OsOther.kt" to "@file:GoBuild(\"!windows\")\n\npackage platform\n\nimport gokotlin.GoBuild\n\nfun osName(): String = \"other\"\n",
    )

    private val platformMain = "package app\n\nimport platform.Conn\nimport platform.Endpoint\nimport platform.describe\n\nfun main() {\n    println(describe())\n    println(Conn(\"db\").open())\n    println(mapOf(Endpoint(\"h\", 1) to 1)[Endpoint(\"h\", 1)])\n    println(banner())\n}\n"

    private val platformApp = mapOf(
        "app/Main.kt" to platformMain,
        "app/BannerFast.kt" to "@file:GoBuild(\"gokt_fast\")\n\npackage app\n\nimport gokotlin.GoBuild\n\nfun banner(): String = \"fast build\"\n",
        "app/BannerSafe.kt" to "@file:GoBuild(\"!gokt_fast\")\n\npackage app\n\nimport gokotlin.GoBuild\n\nfun banner(): String = \"safe build\"\n",
    )

    @Test
    fun `a library with GoBuild files builds as under A, every variant vets and runs, cached and uncached gen are byte-identical`(@TempDir dir: Path) {
        val p = project(dir, platform, platformApp)
        val a = underA(p, out = "gen-a")
        assertEquals(0, a.exitCode, (a.diagnostics + listOfNotNull(a.internalError)).joinToString("\n"))
        val b = underB(p)
        assertEquals(0, b.result.exitCode, (b.result.diagnostics + listOfNotNull(b.result.internalError)).joinToString("\n"))
        OutputFiles.prune(p.app.resolve("gen"), b.result.outputs, removeEmptyRoot = true)
        val gen = tree(p.app.resolve("gen"))
        val genA = tree(p.app.resolve("gen-a"))
        assertEquals(genA.keys, gen.keys)
        // byte for byte A's Go: the program's (its //line paths are relative, gen-a lies beside gen) and the library's (outside the program's root: absolute //line paths)
        for (f in gen.keys.filter { it.endsWith(".go") }) assertEquals(genA.getValue(f), gen.getValue(f), f)
        assertTrue(gen.getValue("platform/DriverFast.go").contains("\n//go:build gokt_fast\n"), gen.getValue("platform/DriverFast.go"))
        assertTrue(gen.getValue("platform/OsOther.go").contains("\n//go:build !windows\n"))
        // the marks of internal exports: A's file is its last pass's (ADR-0042 #5), the library's entry has those of every pass
        assertEquals(genA.getValue(Driver.MARKS_FILE) + "internal platform SafeOnly\n", gen.getValue(Driver.MARKS_FILE))
        // the header of each constrained source keeps its constraint; the program was compiled against them selection by selection
        val headers = Files.walk(dir.resolve("cache/libs")).use { s -> s.filter { it.toString().endsWith(".kt") && "/header/" in it.toString() }.toList() }
        assertTrue(headers.any { it.endsWith("platform/DriverFast.kt") && "@file:GoBuild(\"gokt_fast\")" in Files.readString(it) }, headers.toString())
        go(p.app, "vet", "./gen/...")
        go(p.app, "vet", "-tags=gokt_fast", "./gen/...")
        go(p.app, "build", "-o", dir.resolve("win.exe").toString(), "./gen/cmd/app", env = mapOf("GOOS" to "windows", "GOARCH" to "amd64", "CGO_ENABLED" to "0"))
        assertEquals("driver=safe os=other\nsafe:db/3\n1\nsafe build\n", go(p.app, "run", "./gen/cmd/app"))
        assertEquals("driver=fast os=other\nfast:db\n1\nfast build\n", go(p.app, "run", "-tags=gokt_fast", "./gen/cmd/app"))
        // a hit and a build that does not read the cache write the same bytes
        assertEquals(emptyList<String>(), underB(p).compiled)
        assertEquals(gen, tree(p.app.resolve("gen")))
        assertEquals(listOf(NAME), underB(p, read = false).compiled)
        assertEquals(gen, tree(p.app.resolve("gen")))
    }

    @Test
    fun `an internal declaration of one variant of a GoBuild library is closed to the program as under A`(@TempDir dir: Path) {
        val p = project(dir, platform, platformApp + ("app/Main.kt" to platformMain.replace("    println(banner())\n", "    println(banner() + level() + safeOnly())\n").replace("import platform.describe\n", "import platform.describe\nimport platform.level\nimport platform.safeOnly\n")))
        val a = underA(p, out = "gen-a")
        val b = underB(p).result
        assertEquals(1, a.exitCode, a.diagnostics.joinToString("\n"))
        assertEquals(1, b.exitCode, b.diagnostics.joinToString("\n"))
        val errorsA = a.diagnostics.filter { ": error: " in it || it.startsWith("note: ") }
        val errorsB = b.diagnostics.filter { ": error: " in it || it.startsWith("note: ") }
        assertTrue(errorsA.any { "'safeOnly' is internal in the dependency $NAME" in it } && errorsA.any { "'level' is internal" in it }, errorsA.joinToString("\n"))
        assertEquals(errorsA, errorsB)
    }

    @Test
    fun `a warning in a library's inline body is reported once, at the library's source, not again at its header`(@TempDir dir: Path) {
        val p = project(dir, mapOf("greet/Greet.kt" to "package greet\n\n@Deprecated(\"use new\")\nfun old(): Int = 1\n\ninline fun useOld(f: () -> Int): Int = old() + f()\n"),
            mapOf("app/Main.kt" to "package app\n\nimport greet.useOld\n\nfun main() {\n    println(useOld { 2 })\n}\n"))
        val a = underA(p, out = "gen-a")
        val b = underB(p).result
        assertEquals(0, b.exitCode, b.diagnostics.joinToString("\n"))
        assertEquals(listOf("${p.lib.resolve("src/main/kotlin/greet/Greet.kt")}:6:40: warning: 'fun old(): Int' is deprecated. use new."), a.diagnostics)
        // the library's compile names the dependency and the path below its root (P-198e); the program's analysis of the header adds nothing
        assertEquals(listOf("$NAME: src/main/kotlin/greet/Greet.kt:6:40: warning: 'fun old(): Int' is deprecated. use new."), b.diagnostics)
    }

    private companion object {
        const val NAME = "path: ../lib"
    }
}
