import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P-252a: the project resolution of a build in the native `gokt` (Resolve.kt): the root, the sources, the dependency graph with the messages of the JVM CLI, the go.mod helpers,
 * the request and the response of the JVM compiler, the command line of `build|run|test`.
 */
class ResolveTest : TempDirTest() {
    private fun project(dir: String, module: String, files: List<Pair<String, String>>): String {
        writeText(join(dir, "go.mod"), "module $module\n\ngo 1.26\n")
        for (f in files) writeText(join(dir, f.first), f.second)
        return dir
    }

    private fun noFetch(m: String, v: String, by: String): String = throw GoktException("no fetch of $m@$v ($by)")

    private fun message(block: () -> Unit): String = assertFailsWith<GoktException> { block() }.message ?: ""

    @Test
    fun `the root, the module, the sources and the tests`() {
        val d = tempDir()
        project(d, "\"example.com/app\"", listOf(
            Pair("src/main/kotlin/app/Main.kt", "package app\n"),
            Pair("src/main/kotlin/app/a/A.kt", "package app.a\n"),
            Pair("src/test/kotlin/app/MainTest.kt", "package app\n"),
            Pair("src/testFixtures/kotlin/app/Fixtures.kt", "package app\n"),
            Pair("src/main/kotlin/notes.txt", "x"),
        ))
        val p = resolveProject(join(d, "src", "main"), false, ::noFetch)
        assertEquals(d, p.root)
        assertEquals("example.com/app", p.module, "quotes removed")
        assertEquals(listOf(join(d, "src/main/kotlin/app/Main.kt"), join(d, "src/main/kotlin/app/a/A.kt")).sorted(), p.mainSources)
        assertEquals(emptyList<String>(), p.testSources)
        assertEquals(emptyList<String>(), p.fixtureSources, "a build without the tests has no fixtures (P-296)")
        assertEquals(listOf(join(d, "src/testFixtures/kotlin/app/Fixtures.kt"), join(d, "src/test/kotlin/app/MainTest.kt")).sorted(), p.uncompiledTests, "the tests and fixtures that this build does not compile")
        val t = resolveProject(d, true, ::noFetch)
        assertEquals(listOf(join(d, "src/test/kotlin/app/MainTest.kt")), t.testSources)
        assertEquals(listOf(join(d, "src/testFixtures/kotlin/app/Fixtures.kt")), t.fixtureSources)
        assertEquals(emptyList<String>(), t.uncompiledTests)
        assertEquals(t.mainSources + t.fixtureSources + t.testSources, t.appSources)
    }

    @Test
    fun `the fixtures of a path dependency are compiled in a test build, a module dependency has none (P-307)`() {
        val ws = tempDir()
        val cache = join(ws, "cache")
        project(join(cache, "x@v1.0.0"), "example.com/x", listOf(Pair("src/main/kotlin/x/X.kt", "package x\n"), Pair("src/testFixtures/kotlin/x/XFixtures.kt", "package x\n")))
        project(join(ws, "lib"), "example.com/lib", listOf(Pair("src/main/kotlin/lib/L.kt", "package lib\n"), Pair("src/testFixtures/kotlin/lib/Fx.kt", "package lib\n")))
        val app = project(join(ws, "app"), "example.com/app", listOf(
            Pair("src/main/kotlin/app/Main.kt", "package app\n"),
            Pair("src/testFixtures/kotlin/app/Own.kt", "package app\n"),
            Pair("gokt.yaml", "dependencies:\n  - path: ../lib\n  - module: example.com/x@v1.0.0\n"),
        ))
        fun fetch(m: String, v: String, by: String): String = join(cache, "${m.substringAfterLast('/')}@$v")
        val lib = join(ws, "lib", "src/main/kotlin/lib/L.kt")
        val libFixture = join(ws, "lib", "src/testFixtures/kotlin/lib/Fx.kt")
        val plain = resolveProject(app, false, ::fetch)
        assertEquals(listOf(lib), plain.libraries[0].sources, "a build without the tests compiles no fixture")
        assertEquals(emptyList<String>(), plain.allFixtureSources)
        val t = resolveProject(app, true, ::fetch)
        assertEquals(listOf(lib, libFixture), t.libraries[0].sources, "the fixtures follow the library's sources")
        assertEquals(listOf(libFixture), t.libraries[0].fixtureSources)
        assertEquals(emptyList<String>(), t.libraries[1].fixtureSources, "a module dependency ships without fixtures")
        assertEquals(listOf(join(cache, "x@v1.0.0", "src/main/kotlin/x/X.kt")), t.libraries[1].sources)
        assertEquals(listOf(join(app, "src/testFixtures/kotlin/app/Own.kt"), libFixture), t.allFixtureSources)
        assertEquals(t.mainSources + t.fixtureSources, t.appSources, "the library's fixture is not the project's own file")
        assertTrue(compiledSources(t).contains(libFixture), "it is part of the digest of a no-op build")
        assertTrue(compileRequestJson(t, CompileOptions(false, emptyList(), false)).contains("\"fixtures\": [" + jsonString(join(app, "src/testFixtures/kotlin/app/Own.kt")) + "," + jsonString(libFixture) + "]"))
    }

    @Test
    fun `the problems of a project are the JVM's messages`() {
        val none = tempDir()
        assertEquals("no go.mod found in $none or any parent directory: run gokt inside a Go module (go mod init <module>)", message { resolveProject(none, false, ::noFetch) })
        val yamlOnly = join(tempDir(), "app")
        writeText(join(yamlOnly, "gokt.yaml"), "source: src\n")
        assertEquals(noGoModMessage(yamlOnly), message { resolveProject(yamlOnly, false, ::noFetch) })
        val noModule = tempDir()
        writeText(join(noModule, "go.mod"), "go 1.26\n")
        assertEquals("${join(noModule, "go.mod")} has no module line", message { resolveProject(noModule, false, ::noFetch) })
        val noSources = project(tempDir(), "example.com/x", emptyList())
        assertEquals("no Kotlin sources: ${join(noSources, "src/main/kotlin")} does not exist", message { resolveProject(noSources, false, ::noFetch) })
        writeText(join(noSources, "gokt.yaml"), "source: kt\n")
        assertEquals("no Kotlin sources: ${join(noSources, "kt")} does not exist (source in gokt.yaml)", message { resolveProject(noSources, false, ::noFetch) })
        ensureDir(join(noSources, "kt"))
        assertEquals("no .kt files below ${join(noSources, "kt")}", message { resolveProject(noSources, false, ::noFetch) })
        writeText(join(noSources, "gokt.yaml"), "frob: 1\n")
        assertTrue(message { resolveProject(noSources, false, ::noFetch) }.startsWith("gokt.yaml:1: unknown key 'frob'"))
    }

    @Test
    fun `path and module dependencies, the highest version of the graph wins`() {
        val ws = tempDir()
        val cache = join(ws, "cache")
        // module libraries in a stand-in module cache: x@v1.0.0 requires y@v1.1.0, the app requires y@v1.2.0 and x@v1.0.0
        project(join(cache, "x@v1.0.0"), "example.com/x", listOf(Pair("src/main/kotlin/x/X.kt", "package x\n"), Pair("gokt.yaml", "dependencies:\n  - module: example.com/y@v1.1.0\nbind:\n  nonNull: [os.Getenv]\n")))
        project(join(cache, "y@v1.1.0"), "example.com/y", listOf(Pair("src/main/kotlin/y/Y.kt", "package y\n")))
        project(join(cache, "y@v1.2.0"), "example.com/y", listOf(Pair("src/main/kotlin/y/Y.kt", "package y\n"), Pair("src/main/kotlin/y/More.kt", "package y\n")))
        project(join(ws, "lib"), "example.com/lib", listOf(Pair("src/main/kotlin/lib/L.kt", "package lib\n")))
        writeText(join(ws, "lib", "go.mod"), "module example.com/lib // the library\n\ngo 1.26\n\nrequire (\n\tgithub.com/a/b v1.0.0\n\tgithub.com/c/d v0.2.0 // indirect\n)\n")
        val app = project(join(ws, "app"), "example.com/app", listOf(
            Pair("src/main/kotlin/app/Main.kt", "package app\n"),
            Pair("gokt.yaml", "dependencies:\n  - path: ../lib\n  - module: example.com/y@v1.2.0\n  - module: example.com/x@v1.0.0\nbind:\n  nonNull: [a.B]\n"),
        ))
        val asked = ArrayList<String>()
        val fetch = { m: String, v: String, by: String ->
            asked.add("$m@$v by $by")
            join(cache, "${m.substringAfterLast("/")}@$v")
        }
        val p = resolveProject(app, false, fetch)
        assertEquals(listOf("path: ../lib", "example.com/x@v1.0.0", "example.com/y@v1.2.0"), p.libraries.map { it.name }, "path ones first, then the modules by path")
        assertEquals(listOf("example.com/lib", "example.com/x", "example.com/y"), p.libraries.map { it.module })
        assertNull(p.libraries[0].version)
        assertTrue(p.libraries[0].isPath)
        assertEquals("v1.2.0", p.libraries[2].version)
        assertEquals(2, p.libraries[2].sources.size, "the selected version's files")
        assertEquals(listOf("example.com/y@v1.2.0 by gokt.yaml:3", "example.com/x@v1.0.0 by gokt.yaml:4", "example.com/y@v1.1.0 by example.com/x@v1.0.0"), asked)
        assertEquals(listOf("a.B", "os.Getenv"), p.bindNonNull)
        assertEquals(listOf("github.com/a/b v1.0.0 false", "github.com/c/d v0.2.0 true"), p.libraries[0].requires.map { "${it.module} ${it.version} ${it.indirect}" })
        assertEquals(join(ws, "lib", "src/main/resources"), p.libraries[0].resourcesDir)

        // the problems of a dependency
        writeText(join(app, "gokt.yaml"), "dependencies:\n  - path: ../nowhere\n")
        assertEquals("gokt.yaml:2: path: ../nowhere: ${join(ws, "nowhere")} is not a directory", message { resolveProject(app, false, fetch) })
        ensureDir(join(ws, "nogomod"))
        writeText(join(app, "gokt.yaml"), "dependencies:\n  - path: ../nogomod\n")
        assertEquals("gokt.yaml:2: path: ../nogomod: ${join(ws, "nogomod")} has no go.mod: a gokt library is a Go module (a gokt project)", message { resolveProject(app, false, fetch) })
        project(join(ws, "lib2"), "example.com/lib", listOf(Pair("src/main/kotlin/lib2/L.kt", "package lib2\n")))
        writeText(join(app, "gokt.yaml"), "dependencies:\n  - path: ../lib\n  - path: ../lib2\n")
        assertEquals("gokt.yaml:3: path: ../lib2 and path: ../lib are the same Go module example.com/lib", message { resolveProject(app, false, fetch) })
        writeText(join(ws, "lib", "gokt.yaml"), "dependencies:\n  - path: ../other\n")
        writeText(join(app, "gokt.yaml"), "dependencies:\n  - path: ../lib\n")
        assertTrue(message { resolveProject(app, false, fetch) }.startsWith("path: ../lib: gokt.yaml:2: 'path: ../other' is not allowed in a dependency"))
        writeText(join(ws, "lib", "gokt.yaml"), "")
        writeText(join(app, "gokt.yaml"), "dependencies:\n  - module: example.com/z@v1.0.0\n")
        project(join(cache, "z@v1.0.0"), "example.com/other", listOf(Pair("src/main/kotlin/z/Z.kt", "package z\n")))
        assertEquals("example.com/z@v1.0.0 declares the module path example.com/other in its go.mod (required by gokt.yaml:2)", message { resolveProject(app, false, fetch) })
    }

    @Test
    fun `go_mod requirements, Go's version order and the checksums of go_sum`() {
        val goMod = "module x\n\nrequire a v1.0.0\nrequire (\n\tb v1.2.0 // indirect\n\tc v0.1.0-pre\n)\n"
        assertEquals(listOf("a v1.0.0 false", "b v1.2.0 true", "c v0.1.0-pre false"), goModRequirements(goMod).map { "${it.module} ${it.version} ${it.indirect}" })
        assertEquals("x", goModModule("// c\nmodule x // the module\n"))
        assertNull(goModModule("go 1.26\n"))
        assertTrue(compareGoVersions("v1.2.0", "v1.10.0") < 0)
        assertTrue(compareGoVersions("v1.2.0-rc.1", "v1.2.0") < 0)
        assertTrue(compareGoVersions("v1.2.0-rc.2", "v1.2.0-rc.10") < 0)
        assertTrue(compareGoVersions("v1.2.0-alpha", "v1.2.0-1") > 0, "a number is lower than a word")
        assertEquals(0, compareGoVersions("v1.2.0+meta", "v1.2.0"))
        assertEquals(listOf("a", "b"), whiteFields("a \t b"))
        assertEquals(listOf(""), whiteFields(""))
        val sum = "a v1.0.0/go.mod h1:x=\na v1.1.0 h1:y=\nb v1.2.0/go.mod h1:z=\n"
        assertTrue(sumsComplete(goMod, sum, listOf("a")), "a higher code version counts")
        assertFalse(sumsComplete(goMod, sum, listOf("b")), "no code checksum")
        assertFalse(sumsComplete(goMod, sum, listOf("d")), "not required")
    }

    @Test
    fun `the requirements of the libraries go to the project's go_mod`() {
        val ws = tempDir()
        project(join(ws, "lib"), "example.com/lib", listOf(Pair("src/main/kotlin/lib/L.kt", "package lib\n")))
        writeText(join(ws, "lib", "go.mod"), "module example.com/lib\n\ngo 1.26\n\nrequire (\n\tgithub.com/CaspianVahagn/gokotlin/rt v0.6.0\n\tgithub.com/c/d v0.2.0 // indirect\n\texample.com/repl v1.0.0 // indirect\n)\n")
        val app = project(join(ws, "app"), "example.com/app", listOf(Pair("src/main/kotlin/app/Main.kt", "package app\n"), Pair("gokt.yaml", "dependencies:\n  - path: ../lib\n")))
        writeText(join(app, "go.mod"), "module example.com/app\n\ngo 1.26\n\nreplace example.com/repl => ../repl")
        val p = resolveProject(app, false, ::noFetch)
        assertEquals(listOf("github.com/c/d"), wantedModules(readText(join(app, "go.mod")), p.libraries).map { it.module }, "not rt, not a replaced module")
        val sync = syncGoMod(app, p.libraries)
        assertEquals(listOf("github.com/c/d@v0.2.0"), sync.indirect)
        assertTrue(sync.direct.isEmpty())
        assertEquals("module example.com/app\n\ngo 1.26\n\nreplace example.com/repl => ../repl\n\nrequire (\n\tgithub.com/c/d v0.2.0 // indirect\n)\n", readText(join(app, "go.mod")))
        assertFalse(syncGoMod(app, p.libraries).changed, "a second sync writes nothing")
        assertEquals("1 module that the dependencies require indirectly", goModChange(sync))
        assertEquals("a@v1, b@v2 (needed by the dependencies) and 2 modules that they require indirectly", goModChange(GoModSync(listOf("a@v1", "b@v2"), listOf("c@v1", "d@v1"))))
        assertEquals("a@v1 (needed by the dependencies)", goModChange(GoModSync(listOf("a@v1"), emptyList())))
        writeSourceRoots(p)
        assertEquals(join(ws, "lib", "src/main/kotlin") + "\n", readText(join(app, "build", "gokt", "dependencies.txt")))
    }

    @Test
    fun `the binding cache of a project is the workspace's when its go_work uses the project`() {
        val ws = tempDir()
        writeText(join(ws, "go.work"), "go 1.26\n\nuse (\n\t./a\n)\n")
        ensureDir(join(ws, "a"))
        ensureDir(join(ws, "b"))
        assertEquals(join(ws, "build", "gokt", "cache"), bindCacheDir(join(ws, "a")))
        assertEquals(join(ws, "b", "build", "gokt", "cache"), bindCacheDir(join(ws, "b")), "a go.work that does not use it")
        val alone = tempDir()
        assertEquals(join(alone, "build", "gokt", "cache"), bindCacheDir(alone))
    }

    @Test
    fun `the compile request is the same bytes for the same project and the response is read`() {
        val d = tempDir()
        project(d, "example.com/app", listOf(
            Pair("src/main/kotlin/app/Main.kt", "package app\n"),
            Pair("src/main/kotlin/app/Ünï \"q\".kt", "package app\n"),
            Pair("gokt.yaml", "program: tool\nbind:\n  extra: [net/http]\n"),
        ))
        val p = resolveProject(d, false, ::noFetch)
        val text = compileRequestJson(p, CompileOptions(false, listOf("a", "b"), true))
        assertEquals(text, compileRequestJson(resolveProject(d, false, ::noFetch), CompileOptions(false, listOf("a", "b"), true)))
        val o = parseJson(text) as JsonObject
        assertEquals(1, o.int("format"))
        assertEquals(GOKT_GO_VERSION, o.string("gokt"))
        assertEquals("tool", o.string("program"))
        assertEquals(d, o.string("root"))
        val sources = (o.get("sources") as JsonArray).items.map { (it as JsonText).text }
        assertEquals(p.mainSources, sources, "the file names survive the JSON")
        val bind = o.get("bind") as JsonObject
        assertFalse((bind.get("transitive") as JsonBool).value)
        assertEquals(listOf("net/http"), (bind.get("extra") as JsonArray).items.map { (it as JsonText).text })
        assertEquals(join(d, "build", "gokt", "response.json"), o.string("response"))

        val r = parseCompileResponse("{\"format\":1,\"exit\":0,\"program\":\"gen/cmd/tool\",\"goPackage\":\"main\",\"packages\":[{\"kotlin\":\"app\",\"importPath\":\"x\",\"dir\":\"y\"}]}\n")
        assertEquals(0, r.exit)
        assertEquals("gen/cmd/tool", r.program)
        assertNull(parseCompileResponse("{\"format\":1,\"exit\":1,\"program\":null,\"goPackage\":null,\"packages\":[]}").program)
        assertFailsWith<JsonException> { parseCompileResponse("{\"format\":2,\"exit\":0}") }
        assertFailsWith<JsonException> { parseCompileResponse("{\"format\":1,") }
    }

    @Test
    fun `the JSON reader`() {
        val v = parseJson(" {\"a\": [1, -2.5e3, true, false, null, \"x\\\"\\\\\\n\\u00e9\\ud83d\\ude00\"], \"é\": {}} ") as JsonObject
        val a = (v.get("a") as JsonArray).items
        assertEquals("1", (a[0] as JsonNumber).text)
        assertEquals("-2.5e3", (a[1] as JsonNumber).text)
        assertTrue(a[4] is JsonNull)
        assertEquals("x\"\\\né😀", (a[5] as JsonText).text)
        assertTrue(v.get("é") is JsonObject)
        for (bad in listOf("", "{", "[1,]", "{\"a\" 1}", "\"open", "tru", "{} x", "\"\\u12\"")) assertFailsWith<JsonException> { parseJson(bad) }
    }

    @Test
    fun `the command line of build, run and test as the JVM CLI reads it`() {
        val build = CommandTable.find("build")!!
        val run = CommandTable.find("run")!!
        val p = parseCommandLine(build, listOf("--tests", "--tags", "a", "--tags=b,c", "--bind-transitive=0"))
        assertTrue(p.has("--tests"))
        assertEquals("b,c", p.flags["--tags"], "the last one wins")
        assertEquals("0", p.flags["--bind-transitive"])
        val r = parseCommandLine(run, listOf("--no-cache", "--", "a", "--tags", "b"))
        assertEquals(listOf("a", "--tags", "b"), r.program)
        assertTrue(r.has("--no-cache"))
        val bad = listOf(
            Pair(listOf("--", "x"), "gokt build takes no program arguments after --"),
            Pair(listOf("x"), "unexpected argument 'x' for gokt build"),
            Pair(listOf("--nope"), "unknown option '--nope' for gokt build"),
            Pair(listOf("--tests=1"), "--tests takes no value"),
            Pair(listOf("--tags"), "--tags needs a value <a,b>"),
            Pair(listOf("--tags", "--tests"), "--tags needs a value <a,b>"),
        )
        for (b in bad) assertEquals(b.second, assertFailsWith<UsageProblem> { parseCommandLine(build, b.first) }.message, "${b.first}")
        assertEquals(listOf("a", "b.c", "x_1"), parseTags(" a, b.c,,x_1 ", "--tags"))
        assertEquals("GOKT_TAGS needs Go build tags (letters, digits, _ and .) separated by commas, got 'a-b'", message { parseTags("a-b", "GOKT_TAGS") })
        assertEquals(26, goVersionMinor("go1.26.11"))
        assertEquals(27, goVersionMinor("go1.27rc1"))
        assertNull(goVersionMinor("devel go1.27-abc"))
        assertNull(goVersionProblem("go1.26.0"))
        assertEquals("Go 1.26 or newer required (found go1.25.3); install it from https://go.dev/dl/ and make sure it is first on PATH", goVersionProblem("go1.25.3\n"))
    }
    @Test
    fun `bind transitive is the flag, then GOKT_BIND_TRANSITIVE, then gokt yaml, then on (P-03)`() {
        val off = GoktYaml(bindTransitive = false)
        val on = GoktYaml(bindTransitive = true)
        fun r(flag: Boolean?, config: GoktYaml, env: String): Boolean = resolveTransitive(flag, config) { k -> if (k == "GOKT_BIND_TRANSITIVE") env else "" }
        assertEquals(true, r(null, GoktYaml(), ""), "default")
        assertEquals(false, r(null, off, ""), "gokt.yaml")
        assertEquals(true, r(null, off, "1"), "the variable wins over the file")
        assertEquals(false, r(null, on, "0"))
        assertEquals(false, r(null, GoktYaml(), "0"))
        assertEquals(false, r(null, off, "yes"), "an unrecognised value does not count: the file decides")
        assertEquals(true, r(true, off, "0"), "the flag wins over both")
        assertEquals(false, r(false, on, "1"))
    }

    @Test
    fun `the Go version check reads release, candidate and distribution strings and wants 1_26 or newer (P-50)`() {
        assertEquals(26, goVersionMinor("go1.26.11"))
        assertEquals(27, goVersionMinor("go1.27rc1"))
        assertEquals(27, goVersionMinor("go1.27.2-X:nodwarf5"))
        assertEquals(9, goVersionMinor("go1.9"))
        assertNull(goVersionMinor("devel go1.28-abc"))
        assertNull(goVersionMinor("unknown"))
        for (v in listOf("go1.25.9", "go1.24", "go1.9.7")) {
            val p = goVersionProblem(v)
            assertTrue(p != null && p.startsWith("Go 1.26 or newer required") && p.contains(v), "$v: $p")
        }
        for (v in listOf("go1.26.0", "go1.26.11", "go1.27.2-X:nodwarf5", "go1.28rc1", "devel go1.29-abc")) assertNull(goVersionProblem(v), v)
    }

    @Test
    fun `the cache of a project listed in the nearest go_work is below that go_work, quoted, rooted and nested (P-183)`() {
        val tmp = tempDir()
        val ws = join(tmp, "ws")
        writeText(join(ws, "go.work"), "go 1.26\n\n// gokt:projects begin\nuse ./core\nuse (\n\t./apps/one\n\t\"./apps/two\" // quoted\n)\n// gokt:projects end\n")
        for (p in listOf("core", "apps/one", "apps/two", "apps/three")) writeText(join(ws, p, "go.mod"), "module example.com/x\n\ngo 1.26\n")
        assertEquals(join(ws, "build", "gokt", "cache"), bindCacheDir(join(ws, "core")))
        assertEquals(join(ws, "build", "gokt", "cache"), bindCacheDir(join(ws, "apps/one")))
        assertEquals(join(ws, "build", "gokt", "cache"), bindCacheDir(join(ws, "apps/two")))
        assertEquals(join(ws, "apps/three", "build", "gokt", "cache"), bindCacheDir(join(ws, "apps/three")), "not listed: its own")
        // the root project of a workspace (`use .`, genki) keeps its own directory, which is the one of the workspace
        writeText(join(tmp, "root", "go.work"), "go 1.26\n\nuse .\nuse ./app\n")
        ensureDir(join(tmp, "root", "app"))
        assertEquals(join(tmp, "root", "build", "gokt", "cache"), bindCacheDir(join(tmp, "root")))
        assertEquals(join(tmp, "root", "build", "gokt", "cache"), bindCacheDir(join(tmp, "root", "app")))
        // the nearest go.work decides, as for the Go tools
        writeText(join(ws, "apps", "go.work"), "go 1.26\n\nuse ./three\n")
        assertEquals(join(ws, "apps", "build", "gokt", "cache"), bindCacheDir(join(ws, "apps/three")))
        assertEquals(join(ws, "apps/one", "build", "gokt", "cache"), bindCacheDir(join(ws, "apps/one")), "the nearest go.work does not list it")
    }
}
