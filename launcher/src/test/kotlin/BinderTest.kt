import go.os.chmod
import go.os.environ
import go.os.exec.lookPathResult
import go.os.getenv
import go.os.setenv
import go.os.symlink
import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * P-260: the native binder ([GoBinder], Binding.kt) with the real `go` (offline: local replaces, `GOPROXY=off`) and a fake `gokt-bind`. These cases were the unit tests of
 * the JVM's `GoBindings`, `BindingCache` and `BindRunner` (compiler/driver: GoImportScanTest, BlankImportProblemsTest, GoNameResolutionTest, BindClosureKeysTest,
 * BindingCacheTest), which P-260 removed with the JVM binder; the launcher's binder was a port of it with the same keys and messages.
 */
class BinderTest : TempDirTest() {
    private val offline = listOf("GOPROXY=off", "GOFLAGS=")

    private fun write(file: String, text: String): String {
        writeText(file, text)
        return file
    }

    /** The binder of the Go module [root] as a build makes it: its work directory and cache below `build/gokt`, transitive, the environment [env] over this process's. */
    private fun binder(
        root: String, env: List<String> = offline, tags: List<String> = emptyList(), cache: String = join(root, "build", "gokt", "cache"), goVersion: String? = goToolchainVersion(),
        ext: List<ExtSource> = emptyList(), log: (String) -> Unit = { _ -> },
    ): GoBinder = GoBinder(root, join(root, "build", "gokt"), cache, true, emptyList(), tags, emptyList(), env, goVersion, ext, log)

    /** A scratch module of loose sources ([LOOSE_MODULE]): the standard library only. */
    private fun looseModule(): String {
        val dir = tempDir()
        write(join(dir, "go.mod"), LOOSE_MODULE)
        return dir
    }

    // ---------------------------------------------------------------- the toolchain of another version (P-260)

    private fun noFetch(m: String, v: String, by: String): String = throw GoktException("no fetch of $m@$v ($by)")

    @Test
    fun `the binder of a project is refused for a compiler of another version, in one line with exit 2, before anything is bound (P-260)`() {
        val d = tempDir()
        write(join(d, "go.mod"), "module example.com/app\n\ngo 1.26\n")
        write(join(d, "src", "main", "kotlin", "Main.kt"), "import go.strings.toUpper\n\nfun main() { println(toUpper(\"x\")) }\n")
        val project = resolveProject(d, false, ::noFetch)
        val other = "v0.0.1-other"
        val e = assertFailsWith<GoktException> { projectBinder(testSettings(tempDir()), other, "", project, true, emptyList(), null) }
        assertEquals(2, e.exitCode)
        assertEquals("this gokt ($GOKT_GO_VERSION) writes the stubs of gokt $GOKT_GO_VERSION, the compiler is gokt $other: use gokt $other (go install github.com/CaspianVahagn/gokotlin/gokt@$other)", e.message)
        assertFalse(exists(join(d, "build")), "nothing bound, nothing written")
    }

    // ---------------------------------------------------------------- the packages of the sources (P-60, P-200)

    @Test
    fun `an aliased import and a qualified name bind their package, an unbound name binds nothing`() {
        val dir = looseModule()
        val f = write(
            join(dir, "a.kt"),
            "import go.archive.tar.newReader as tarReader\nimport go.compress.gzip.newReader as gzipReader\nimport go.os.*\n\nfun main() {\n" +
                "    println(go.path.filepath.base(\"a/b\"))\n    println(go.nosuch.pkg.f(1))\n}\n",
        )
        assertEquals(listOf("archive/tar", "compress/gzip", "os", "path/filepath"), binder(dir).request(listOf(f)).packages)
    }

    @Test
    fun `every form of a directive binds its package, a name in a comment or string binds nothing (P-200)`() {
        val dir = looseModule()
        val text = "import go.fmt.println // print\nimport go.strings.toUpper;\nimport go.crypto.`md5`.sum\nimport go.compress\n    .gzip.newReader\n  import go.unicode.utf8.*\n" +
            "import go.bytes.Buffer; import go.encoding.`hex`.encodeToString as hexOf\n\n// go.os.Args in a comment, go.net.http in KDoc and a string\n/** [go.net.http.get] */\n" +
            "fun main() {\n    println(\"go.net.url.parse\")\n    println(go\n        .path\n        .base(\"a/b\"))\n    val t: go.time.Duration? = null\n}\n"
        val f = write(join(dir, "a.kt"), text)
        assertEquals(listOf("bytes", "compress/gzip", "crypto/md5", "encoding/hex", "fmt", "path", "strings", "time", "unicode/utf8"), binder(dir).request(listOf(f)).packages)
    }

    @Test
    fun `the request names the packages imported as a qualifier, in every form of the directive, and no member or star import (P-303)`() {
        val dir = looseModule()
        val text = "import go.crypto.sha256\nimport go.encoding.json as js\nimport go.`encoding`.hex; // the hex\nimport go\n    .math.rand\nimport go.crypto.md5.sum\n" +
            "import go.strings.*\nimport go.unicode.*\nimport go.os.exec.command as cmd\n\nfun main() {\n    println(go.time.now())\n    println(go.path.base(\"a\"))\n}\n"
        val f = write(join(dir, "a.kt"), text)
        val r = binder(dir).request(listOf(f))
        assertEquals(listOf("crypto/md5", "crypto/sha256", "encoding/hex", "encoding/json", "math/rand", "os/exec", "path", "strings", "time", "unicode"), r.packages)
        assertEquals(listOf("crypto/sha256", "encoding/hex", "encoding/json", "math/rand"), r.qualifiers)

        // without a qualifier import: the same packages, no qualifier; the requests differ only in that
        val g = write(join(dir, "b.kt"), "import go.crypto.sha256.*\nimport go.crypto.sha256.new\n\nfun main() {}\n")
        val plain = binder(dir).request(listOf(g))
        assertEquals(listOf("crypto/sha256"), plain.packages)
        assertEquals(emptyList(), plain.qualifiers)
        val h = write(join(dir, "c.kt"), "import go.crypto.sha256\nimport go.crypto.sha256.new\n\nfun main() {}\n")
        val qualified = binder(dir).request(listOf(h))
        assertEquals(plain.packages, qualified.packages)
        assertEquals(listOf("crypto/sha256"), qualified.qualifiers)
        assertFalse(plain.same(qualified))
        assertTrue(plain.plus(qualified).same(qualified))
    }

    /** The extension sources of the checkout (stdlib/ext), as `gokotlin-ext/` of the toolchain's jar holds them. */
    private fun checkoutExtensions(): List<ExtSource> {
        val root = findUp(join("stdlib", "ext"))
        return kotlinFiles(root).map { f ->
            val rel = relSlash(root, f)
            val text = readText(f)
            ExtSource(rel.substringBefore("/"), rel, text, extGoPackages(text))
        }
    }

    @Test
    fun `the request selects an extension by its parsed import, not by a comment (P-200)`() {
        val dir = looseModule()
        val a = write(join(dir, "a.kt"), "import gokotlin.concurrent.group\n// gokotlin.http is not used here\nfun main() {}\n")
        val r = binder(dir, ext = checkoutExtensions()).request(listOf(a))
        assertEquals(listOf("concurrent"), r.extensions)
        assertEquals(listOf("context", "sync", "sync/atomic", "time"), r.packages)
    }

    // ---------------------------------------------------------------- @file:GoBlankImport (P-205, ADR-0013)

    private fun blankProblems(text: String): List<String> {
        val dir = looseModule()
        val f = write(join(dir, "Main.kt"), text)
        return binder(dir).blankImportProblems(listOf(f), dir).map { it.substringBefore(": not a Go package") }
    }

    @Test
    fun `every form of the blank import annotation is checked, a known package and a comment are not reported`() {
        val q3 = "\"\"\""
        val text = "@file:GoBlankImport(\"example.org/nope/driver\") // the driver\n@file:GoBlankImport(\"time/tzdata\")\n" +
            "@file:gokotlin.GoBlankImport(path = \"example.org/named\") @file:GoBlankImport(${q3}example.org/raw$q3)\n" +
            "@file:[GoBlankImport(\"example.org/list\") GoBuild(\"linux\")]\n  @file:Blank(\"example.org/alias\")\n// @file:GoBlankImport(\"example.org/comment\")\n\n" +
            "package app\n\nimport gokotlin.GoBlankImport\nimport gokotlin.GoBlankImport as Blank\n\nval s = \"@file:GoBlankImport(\\\"example.org/string\\\")\"\n"
        assertEquals(
            listOf(
                "Main.kt:1:1: error: @GoBlankImport(\"example.org/nope/driver\")",
                "Main.kt:3:1: error: @GoBlankImport(\"example.org/named\")",
                "Main.kt:3:58: error: @GoBlankImport(\"example.org/raw\")",
                "Main.kt:4:8: error: @GoBlankImport(\"example.org/list\")",
                "Main.kt:5:3: error: @GoBlankImport(\"example.org/alias\")",
            ),
            blankProblems(text),
        )
    }

    @Test
    fun `a file without the blank import annotation, or with a path that is no literal, has no problem here`() {
        assertEquals(emptyList<String>(), blankProblems("package app\n\nfun main() {}\n"))
        // the backend reports a path that is no string literal (`@GoBlankImport needs a string literal`)
        assertEquals(emptyList<String>(), blankProblems("@file:GoBlankImport(P)\n\npackage app\n\nconst val P = \"example.org/x\"\n"))
    }

    // ---------------------------------------------------------------- the resolution of go.* names (P-229)

    /**
     * `example.com/dep` (replaced by `../dep`): packages at several depths, a directory whose name Kotlin cannot spell (`foo-bar`), a package with an error of its own, one
     * that imports a missing package, one whose files are all behind a build tag, a directory without Go files above a package, a directory with tests only, an import cycle,
     * and a nested module `example.com/dep/nested` that is required too. The consumer `example.com/a` has a package of its own. Returns the directory of `example.com/a`.
     */
    private fun resolutionFixture(tmp: String): String {
        write(join(tmp, "dep", "go.mod"), "module example.com/dep\n\ngo 1.26\n")
        write(join(tmp, "dep", "dep.go"), "package dep\n\nfunc Fn() {}\n")
        write(join(tmp, "dep", "x", "x.go"), "package x\n\nfunc F() int { return 1 }\n")
        write(join(tmp, "dep", "deep", "a", "a.go"), "package a\n\ntype T int\n")
        write(join(tmp, "dep", "deep", "a", "b", "b.go"), "package b\n\ntype T int\n")
        write(join(tmp, "dep", "empty", "c", "c.go"), "package c\n\ntype T int\n")
        write(join(tmp, "dep", "foo-bar", "fb.go"), "package foobar\n\nfunc G() {}\n")
        write(join(tmp, "dep", "syntax", "s.go"), "package syntax\n\nfunc {\n")
        write(join(tmp, "dep", "broken", "br.go"), "package broken\n\nimport \"example.com/dep/missing\"\n\nvar V = missing.X\n")
        write(join(tmp, "dep", "tagged", "t.go"), "//go:build foo\n\npackage tagged\n\nfunc T() {}\n")
        write(join(tmp, "dep", "testsonly", "t_test.go"), "package testsonly\n")
        write(join(tmp, "dep", "cycle1", "c.go"), "package cycle1\n\nimport _ \"example.com/dep/cycle2\"\n")
        write(join(tmp, "dep", "cycle2", "c.go"), "package cycle2\n\nimport _ \"example.com/dep/cycle1\"\n")
        write(join(tmp, "dep", "usescycle", "u.go"), "package usescycle\n\nimport _ \"example.com/dep/cycle2\"\n")
        write(join(tmp, "dep", "nested", "go.mod"), "module example.com/dep/nested\n\ngo 1.26\n")
        write(join(tmp, "dep", "nested", "n.go"), "package nested\n\nfunc N() {}\n")
        write(join(tmp, "dep", "nested", "inner", "i.go"), "package inner\n\nfunc I() {}\n")
        val a = join(tmp, "a")
        write(
            join(a, "go.mod"),
            "module example.com/a\n\ngo 1.26\n\nrequire (\n\texample.com/dep v0.0.0\n\texample.com/dep/nested v0.0.0\n)\n\n" +
                "replace example.com/dep => ../dep\n\nreplace example.com/dep/nested => ../dep/nested\n",
        )
        write(join(a, "own", "own.go"), "package own\n\nvar V = 1\n")
        return a
    }

    /** Every outcome of the resolution, a duplicate, standard packages; with the package each resolves to (null: not bound). */
    private val resolutions = listOf(
        Pair("example.com.dep.x.F", "example.com/dep/x"), Pair("example.com.dep.deep.a.b.T", "example.com/dep/deep/a/b"), Pair("example.com.dep.deep.a.T", "example.com/dep/deep/a"),
        Pair("example.com.dep.deep.T", "example.com/dep"), Pair("example.com.dep.empty.c.T", "example.com/dep/empty/c"), Pair("example.com.dep.empty.T", "example.com/dep"),
        Pair("example.com.dep.foo_bar.G", "example.com/dep/foo-bar"), Pair("example.com.dep.foo_bar", "example.com/dep/foo-bar"), Pair("example.com.dep.syntax.F", "example.com/dep/syntax"),
        Pair("example.com.dep.broken.V", "example.com/dep/broken"), Pair("example.com.dep.tagged.T", "example.com/dep"), Pair("example.com.dep.testsonly.T", "example.com/dep/testsonly"),
        Pair("example.com.dep.cycle1.X", "example.com/dep/cycle1"), Pair("example.com.dep.Fn", "example.com/dep"), Pair("example.com.dep", "example.com/dep"),
        Pair("example.com.dep.nested.N", "example.com/dep/nested"), Pair("example.com.dep.nested.inner.I", "example.com/dep/nested/inner"),
        Pair("example.com.dep.nested.missing.M", "example.com/dep/nested"), Pair("example.com.a.own.V", null), Pair("example.com.other.Z", null),
        Pair("example.com.dep.x.F", "example.com/dep/x"), Pair("strings.Builder", "strings"), Pair("net.http.Request", "net/http"),
    )

    /** One source per name, so that the package of each name can be told apart. */
    private fun nameSources(dir: String, names: List<String>): List<String> =
        names.mapIndexed { i, n -> write(join(dir, "src", "n$i.kt"), "import go.$n\n\nfun f$i() {}\n") }

    /** Runs [block] with a `go` first on PATH that logs its arguments to [log] and runs the real one; PATH is restored after. */
    private fun withLoggingGo(tmp: String, log: String, block: () -> Unit) {
        val real = lookPathResult("go").getOrNull() ?: throw GoktException("go is not on PATH")
        val bin = join(tmp, "bin")
        val wrapper = write(join(bin, "go"), "#!/bin/sh\nprintf '%s\\n' \"\$*\" >> '$log'\nexec '$real' \"\$@\"\n")
        chmod(wrapper, go.os.FileMode("755".toInt(8)))
        val path = getenv("PATH")
        setenv("PATH", bin + pathListSeparator() + path)
        try {
            block()
        } finally {
            setenv("PATH", path)
        }
    }

    private fun logLines(log: String): List<String> = if (isRegularFile(log)) readText(log).lines().filter { it.isNotEmpty() } else emptyList()

    @Test
    fun `the names resolve to their packages with one probe and one listing per module`() {
        val tmp = tempDir()
        val a = resolutionFixture(tmp)
        val goMod = readText(join(a, "go.mod"))
        val log = join(tmp, "go.log")
        val sources = nameSources(tmp, resolutions.map { it.first })
        var got: List<String?> = emptyList()
        withLoggingGo(tmp, log) {
            val b = binder(a)
            b.resolveNames(sources)
            got = sources.map { b.request(listOf(it)).packages.firstOrNull() }
        }
        assertEquals(resolutions.map { it.second }, got, "pinned: the erroneous packages are found by the listing (-e), a type or function name is not a package")
        val lists = logLines(log).filter { it.startsWith("list") && !it.startsWith("list -m") && it != "list std" }
        assertEquals(1, lists.count { it.startsWith("list -e -f") }, lists.joinToString("\n"))
        assertEquals(
            listOf("list example.com/dep/broken", "list -e example.com/dep/...", "list -e example.com/dep/nested/..."),
            lists.filter { !it.startsWith("list -e -f") },
            "one listing per module whose names need it; a package with errors below it is asked on its own",
        )
        assertEquals(goMod, readText(join(a, "go.mod")))
    }

    @Test
    fun `with tags the tagged package is one`() {
        val tmp = tempDir()
        val a = resolutionFixture(tmp)
        val names = listOf("example.com.dep.tagged.T", "example.com.dep.x.F", "example.com.dep.Fn")
        val b = binder(a, tags = listOf("foo"))
        assertEquals(listOf("example.com/dep/tagged", "example.com/dep/x", "example.com/dep"), nameSources(tmp, names).map { b.request(listOf(it)).packages.firstOrNull() })
    }

    @Test
    fun `a request resolves the names of all its sources with one probe, a second request asks only for new names`() {
        val tmp = tempDir()
        val a = resolutionFixture(tmp)
        val log = join(tmp, "go.log")
        val one = write(join(tmp, "src", "one.kt"), "import go.example.com.dep.x.F\nimport go.example.com.dep.deep.a.T\n\nfun main() {}\n")
        val two = write(join(tmp, "src", "two.kt"), "fun f() = go.example.com.dep.deep.a.b.T(1)\n")
        val three = write(join(tmp, "src", "three.kt"), "import go.example.com.dep.Fn\nimport go.example.com.dep.x.F\n\nfun main() {}\n")
        fun probes(): Int = logLines(log).count { it.startsWith("list -e -f") }
        withLoggingGo(tmp, log) {
            val b = binder(a)
            assertEquals(listOf("example.com/dep/deep/a", "example.com/dep/deep/a/b", "example.com/dep/x"), b.request(listOf(one, two)).packages)
            assertEquals(1, probes())
            b.request(listOf(one, two))
            assertEquals(1, probes(), "resolved names are not asked again")
            assertEquals(listOf("example.com/dep", "example.com/dep/x"), b.request(listOf(three)).packages)
            assertEquals(2, probes())
        }
    }

    @Test
    fun `the batched probe says what go list of each candidate alone says`() {
        val tmp = tempDir()
        val a = resolutionFixture(tmp)
        val candidates = listOf(
            "example.com/dep", "example.com/dep/x", "example.com/dep/x/F", "example.com/dep/deep", "example.com/dep/empty", "example.com/dep/foo-bar", "example.com/dep/foo_bar",
            "example.com/dep/syntax", "example.com/dep/broken", "example.com/dep/tagged", "example.com/dep/testsonly", "example.com/dep/cycle1", "example.com/dep/cycle2",
            "example.com/dep/usescycle", "example.com/dep/nested", "example.com/dep/nested/inner", "example.com/a/own", "example.com/other", "strings", "example.com/dep/x@v1.0.0",
            "example.com/dep/...", "all", "./own",
        )
        val env = go.os.environ() + offline + listOf("GOWORK=off", "GOFLAGS=-mod=mod", "GOTOOLCHAIN=local")
        for (tags in listOf(emptyList<String>(), listOf("foo"))) {
            val got = binder(a, tags = tags).probe(a, candidates)
            val tagArgs = if (tags.isEmpty()) emptyList() else listOf("-tags=" + tags.joinToString(","))
            for (c in candidates) {
                val alone = runTool(a, "go", listOf("list") + tagArgs + listOf(c), env).exit == 0
                assertEquals(alone, got[c], "tags $tags: $c")
            }
        }
    }

    @Test
    fun `a plain import path is one argument that go list takes as a path`() {
        for (p in listOf("example.com/dep", "github.com/gin-gonic/gin", "gopkg.in/yaml.v3", "a/_b/c~d+e")) assertTrue(plainImportPath(p), p)
        for (p in listOf("all", "std", "cmd", "example.com/...", "example.com/x@v1", "./x", "../x", "/abs", "-x", "a//b", "a/.hidden", "a b", "")) assertFalse(plainImportPath(p), p)
    }

    // ---------------------------------------------------------------- closure keys (P-183, GK-042)

    /** A module `example.com/dep` (packages x -> y, z on its own, a nested module), `example.com/other`, and two consumers at different depths. */
    private fun closureFixture(tmp: String) {
        write(join(tmp, "dep", "go.mod"), "module example.com/dep\n\ngo 1.26\n")
        write(join(tmp, "dep", "x", "x.go"), "package x\n\nimport \"example.com/dep/y\"\n\nfunc F() y.T { return 0 }\n")
        write(join(tmp, "dep", "y", "y.go"), "package y\n\ntype T int\n")
        write(join(tmp, "dep", "z", "z.go"), "package z\n\nfunc Z() {}\n")
        write(join(tmp, "dep", "nested", "go.mod"), "module example.com/dep/nested\n\ngo 1.26\n")
        write(join(tmp, "dep", "nested", "n.go"), "package nested\n")
        write(join(tmp, "other", "go.mod"), "module example.com/other\n\ngo 1.26\n")
        write(join(tmp, "other", "o", "o.go"), "package o\n\nimport \"strings\"\n\nfunc O() string { return strings.ToUpper(\"o\") }\n")
        write(
            join(tmp, "a", "go.mod"),
            "module example.com/a\n\ngo 1.26\n\nrequire (\n\texample.com/dep v0.0.0\n\texample.com/other v0.0.0\n)\n\nreplace example.com/dep => ../dep\n\nreplace example.com/other => ../other\n",
        )
        write(join(tmp, "a", "own", "own.go"), "package own\n\nimport \"example.com/dep/x\"\n\nvar V = x.F()\n")
        // another module line, another go line, a replace written as another relative path, no requirement of example.com/other
        write(join(tmp, "ws", "b", "go.mod"), "module example.com/b\n\ngo 1.26.0\n\nrequire example.com/dep v0.0.0\n\nreplace example.com/dep => ../../dep\n")
    }

    private fun keyText(keys: Map<String, String>): String = keys.keys.sorted().joinToString("\n") { "$it=${keys[it]}" }

    @Test
    fun `the projects of a workspace get the same key for the same closure, whatever their go_mod says`() {
        val tmp = tempDir()
        closureFixture(tmp)
        val a = binder(join(tmp, "a")).closureKeys(listOf("example.com/dep/x", "strings", "example.com/other/o"))
        val b = binder(join(tmp, "ws", "b")).closureKeys(listOf("example.com/dep/x", "strings"))
        assertEquals(listOf("example.com/dep/x", "example.com/other/o", "strings"), a.keys.sorted(), keyText(a))
        assertEquals(a["example.com/dep/x"], b["example.com/dep/x"])
        assertEquals(a["strings"], b["strings"])
        val again = binder(join(tmp, "a")).closureKeys(listOf("example.com/other/o", "strings", "example.com/dep/x"))
        assertEquals(keyText(a), keyText(again), "the same in every run, whatever the order")
    }

    @Test
    fun `a change in a module of the closure changes the key, a change elsewhere does not`() {
        val tmp = tempDir()
        closureFixture(tmp)
        val packages = listOf("example.com/dep/x", "example.com/other/o", "strings")
        fun keys(): Map<String, String> = binder(join(tmp, "a")).closureKeys(packages)
        val before = keys()

        write(join(tmp, "other", "o", "o.go"), "package o\n\nfunc O() int { return 1 }\n")
        val other = keys()
        assertEquals(before["example.com/dep/x"], other["example.com/dep/x"], "example.com/other is not in the closure of x")
        assertNotEquals(before["example.com/other/o"], other["example.com/other/o"], "an edit of the replaced module of o")
        assertEquals(before["strings"], other["strings"])

        write(join(tmp, "dep", "nested", "n.go"), "package nested\n\nfunc N() {}\n")
        assertEquals(other["example.com/dep/x"], keys()["example.com/dep/x"], "a nested module is not part of example.com/dep")

        write(join(tmp, "dep", "y", "y.go"), "package y\n\ntype T string\n")
        val dep = keys()
        assertNotEquals(other["example.com/dep/x"], dep["example.com/dep/x"], "an edit of a package that x imports")
        write(join(tmp, "dep", "z", "extra.go"), "package z\n")
        assertNotEquals(dep["example.com/dep/x"], keys()["example.com/dep/x"], "a new file of the module (its content is the module at this version)")
    }

    @Test
    fun `another version or replacement of a module of the closure is another key`() {
        val tmp = tempDir()
        closureFixture(tmp)
        val first = binder(join(tmp, "a")).closureKeys(listOf("example.com/dep/x"))
        // the same files at another place, replaced from there: the same key
        for (f in regularFilesBelow(join(tmp, "dep")) { false }) write(join(tmp, "copy", "dep", relSlash(join(tmp, "dep"), f)), readText(f))
        val goMod = join(tmp, "a", "go.mod")
        write(goMod, readText(goMod).replace("=> ../dep", "=> ../copy/dep"))
        assertEquals(keyText(first), keyText(binder(join(tmp, "a")).closureKeys(listOf("example.com/dep/x"))))
        // another required version of the replaced module: another key
        write(goMod, readText(goMod).replace("example.com/dep v0.0.0", "example.com/dep v0.1.0").replace("replace example.com/dep =>", "replace example.com/dep v0.1.0 =>"))
        val other = binder(join(tmp, "a")).closureKeys(listOf("example.com/dep/x"))
        assertEquals(listOf("example.com/dep/x"), other.keys.sorted(), keyText(other))
        assertNotEquals(first["example.com/dep/x"], other["example.com/dep/x"])
    }

    @Test
    fun `packages of the main module, packages with errors, a vendor directory and other GOFLAGS get no closure key`() {
        val tmp = tempDir()
        closureFixture(tmp)
        val a = join(tmp, "a")
        val keys = binder(a).closureKeys(listOf("example.com/a/own", "example.com/missing/p", "example.com/dep/x"))
        assertEquals(listOf("example.com/dep/x"), keys.keys.sorted(), "the main module's package and a package no module provides are keyed by go.mod")
        assertFalse(readText(join(a, "go.mod")).contains("missing"), "the listing does not touch go.mod")
        assertFalse(exists(join(a, "go.sum")), "nor go.sum")
        assertTrue(listNames(join(a, "build", "gokt")).none { it.startsWith("closure-") }, "its copy is removed")

        for (flags in listOf("-mod=vendor", "-modfile=other.mod", "-mod=mod -tags=x")) {
            assertTrue(binder(a, offline + listOf("GOFLAGS=$flags")).closureKeys(listOf("example.com/dep/x")).isEmpty(), flags)
        }
        assertEquals(keys["example.com/dep/x"], binder(a, offline + listOf("GOFLAGS=-mod=mod")).closureKeys(listOf("example.com/dep/x"))["example.com/dep/x"])
        ensureDir(join(a, "vendor"))
        assertTrue(binder(a).closureKeys(listOf("example.com/dep/x")).isEmpty(), "a vendor directory")
    }

    @Test
    fun `a project without the go_sum lines of a required module gets the key of one that has them, and its go_sum stays as it is`() {
        val tmp = tempDir()
        // a file:// Go proxy with example.com/remote v1.0.0 (package r), an own module cache, no checksum database
        val v = join(tmp, "proxy", "example.com", "remote", "@v")
        val goMod = "module example.com/remote\n\ngo 1.26\n"
        write(join(v, "list"), "v1.0.0\n")
        write(join(v, "v1.0.0.info"), "{\"Version\":\"v1.0.0\",\"Time\":\"2024-01-01T00:00:00Z\"}")
        write(join(v, "v1.0.0.mod"), goMod)
        val f = go.os.create(join(v, "v1.0.0.zip"))!!
        val zip = go.archive.zip.newWriter(f)
        for (entry in listOf(Pair("go.mod", goMod), Pair("r/r.go", "package r\n\nfunc R() int { return 1 }\n"))) {
            zip.create("example.com/remote@v1.0.0/${entry.first}")!!.write(entry.second.encodeToByteArray())
        }
        zip.close()
        f.close()
        val proxyEnv = listOf("GOPROXY=file://" + join(tmp, "proxy"), "GOMODCACHE=" + join(tmp, "modcache"), "GOSUMDB=off", "GOFLAGS=-mod=mod", "GOWORK=off")
        val require = "\nrequire example.com/remote v1.0.0\n"
        val first = parentOf(write(join(tmp, "first", "go.mod"), "module example.com/first\n\ngo 1.26\n$require"))
        val second = parentOf(write(join(tmp, "second", "go.mod"), "module example.com/second\n\ngo 1.26\n$require"))
        // the first project has its go.sum complete (as after its first bind), the second has none (its first build)
        assertEquals(0, runTool(first, "go", listOf("mod", "download", "example.com/remote"), go.os.environ() + proxyEnv).exit)
        assertTrue(readText(join(first, "go.sum")).contains("example.com/remote v1.0.0 h1:"))
        val complete = binder(first, proxyEnv).closureKeys(listOf("example.com/remote/r"))
        val fresh = binder(second, proxyEnv).closureKeys(listOf("example.com/remote/r"))
        assertEquals(listOf("example.com/remote/r"), fresh.keys.sorted(), keyText(fresh))
        assertEquals(keyText(complete), keyText(fresh))
        assertFalse(exists(join(second, "go.sum")), "the listing writes the go.sum lines into its copy only")
        assertEquals("module example.com/second\n\ngo 1.26\n$require", readText(join(second, "go.mod")))
        // the module cache is read-only, as Go makes it
        runTool(tmp, "go", listOf("clean", "-modcache"), go.os.environ() + proxyEnv)
    }

    @Test
    fun `a package of a replaced module that is a symbolic link is part of the key`() {
        val tmp = tempDir()
        closureFixture(tmp)
        // dep/y is a link to a directory outside the module: Go reads the package through it
        val outside = parentOf(write(join(tmp, "outside", "y.go"), "package y\n\ntype T int\n"))
        go.os.removeAll(join(tmp, "dep", "y"))
        symlink(outside, join(tmp, "dep", "y"))
        val before = binder(join(tmp, "a")).closureKeys(listOf("example.com/dep/x"))
        assertEquals(listOf("example.com/dep/x"), before.keys.sorted(), keyText(before))
        write(join(outside, "y.go"), "package y\n\ntype T string\n")
        assertNotEquals(before["example.com/dep/x"], binder(join(tmp, "a")).closureKeys(listOf("example.com/dep/x"))["example.com/dep/x"])
    }

    // ---------------------------------------------------------------- the binding cache (ADR-0036, P-132, P-183)

    /** A fake `gokt-bind`: one line per run in [counter], `<out>/<pkg with / as _>.json` per package; [extra] runs at the end (in the module directory). */
    private fun fakeBind(dir: String, counter: String, extra: String = ""): String {
        val script = join(dir, "bin", "gokt-bind")
        write(
            script,
            "#!/bin/sh\necho call >> '$counter'\nout=\"\"; mod=\"\"\nwhile [ \$# -gt 0 ]; do\n  case \"\$1\" in\n    -dir) mod=\"\$2\"; shift ;;\n    -out) out=\"\$2\"; shift ;;\n" +
                "    -tags) shift ;;\n    -*) ;;\n    *) printf '{\"schemaVersion\":1,\"package\":\"%s\"}\\n' \"\$1\" > \"\$out/\$(echo \"\$1\" | tr / _).json\" ;;\n  esac\n  shift\ndone\n$extra",
        )
        chmod(script, go.os.FileMode("755".toInt(8)))
        return script
    }

    private fun calls(counter: String): Int = if (isRegularFile(counter)) readText(counter).lines().count { it.isNotEmpty() } else 0

    /** The module `example.com/app` in `<dir>/mod`, with its own package `p` (keyed by go.mod: a package of the main module has no closure key). */
    private fun appModule(dir: String, goMod: String = "module example.com/app\n\ngo 1.26\n"): String {
        val mod = join(dir, "mod")
        write(join(mod, "go.mod"), goMod)
        write(join(mod, "p", "p.go"), "package p\n")
        return mod
    }

    private fun cacheBinder(mod: String, script: String, cache: String, logs: MutableList<String>, goVersion: String = "go1.27.2", env: List<String> = emptyList()): GoBinder =
        binder(mod, offline + listOf("GOKT_BIND=$script", "GOKT_VERBOSE=1") + env, cache = cache, goVersion = goVersion, log = { line -> logs.add(line) })

    private fun relativeFiles(root: String): List<String> = if (!isDirectory(root)) emptyList() else regularFilesBelow(root) { false }.map { relSlash(root, it) }.sorted()

    @Test
    fun `a second bind with the same go_mod is a hit and runs no gokt-bind, a bind that writes go_sum does not make the next one miss`() {
        val dir = tempDir()
        val counter = join(dir, "calls")
        // the go tool of a bind (go list -mod=mod) adds the checksums of the packages it loads to go.sum in the module directory
        val script = fakeBind(dir, counter, "echo \"example.com/x v1.0.0 h1:abc\" >> go.sum\n")
        val mod = appModule(dir)
        val cache = join(dir, "cache")
        val logs = ArrayList<String>()
        val first = cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertEquals(1, calls(counter))
        assertEquals(listOf("gokt: bind cache miss example.com/app/p"), logs)
        assertTrue(isRegularFile(join(mod, "go.sum")), "the fake bind wrote go.sum")
        logs.clear()
        val second = cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertEquals(1, calls(counter), "no bind for a hit")
        assertEquals(listOf("gokt: bind cache hit example.com/app/p"), logs)
        assertEquals(first, second)
        assertTrue(readText(second[0]).contains("example.com/app/p"))
    }

    @Test
    fun `editing go_sum is not a key, editing go_mod or another go version is a miss (ADR-0036)`() {
        val dir = tempDir()
        val counter = join(dir, "calls")
        val script = fakeBind(dir, counter)
        val mod = appModule(dir)
        write(join(mod, "go.sum"), "")
        val cache = join(dir, "cache")
        val logs = ArrayList<String>()
        cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertEquals(1, calls(counter))

        write(join(mod, "go.sum"), "example.com/y v1.2.3 h1:def\n")
        logs.clear()
        cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertEquals(1, calls(counter), "go.sum is not a key: the go tool writes it during a bind (ADR-0036)")
        assertEquals(listOf("gokt: bind cache hit example.com/app/p"), logs)

        write(join(mod, "go.mod"), "module example.com/app\n\ngo 1.26\n\n// edited\n")
        cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertEquals(2, calls(counter), "a go.mod edit must miss")

        cacheBinder(mod, script, cache, logs, goVersion = "go1.28.0").bind(listOf("example.com/app/p"))
        assertEquals(3, calls(counter), "another go version must miss")
    }

    @Test
    fun `an upgraded gokt-bind does not read the entries of the old one (P-132, Q204)`() {
        val dir = tempDir()
        val counter = join(dir, "calls")
        val script = fakeBind(dir, counter)
        val mod = appModule(dir)
        val cache = join(dir, "cache")
        val logs = ArrayList<String>()
        cacheBinder(mod, script, cache, logs).bind(listOf("strings"))
        cacheBinder(mod, script, cache, logs).bind(listOf("strings"))
        assertEquals(1, calls(counter), "the same binary hits")
        // the upgrade: another binary at the same path
        write(script, readText(script) + "# gokt-bind 0.2.1\n")
        logs.clear()
        cacheBinder(mod, script, cache, logs).bind(listOf("strings"))
        assertEquals(2, calls(counter), "another gokt-bind must miss")
        assertEquals(listOf("gokt: bind cache miss strings"), logs)
        cacheBinder(mod, script, cache, logs).bind(listOf("strings"))
        assertEquals(2, calls(counter), "and the new one then hits")
    }

    @Test
    fun `a go_mod that the bind rewrites is reported and the next build hits (P-132, Q422)`() {
        val dir = tempDir()
        val counter = join(dir, "calls")
        val script = fakeBind(dir, counter, "grep -q pinned \"\$mod/go.mod\" || printf '// pinned\\n' >> \"\$mod/go.mod\"\n")
        val mod = appModule(dir)
        val cache = join(dir, "cache")
        val logs = ArrayList<String>()
        cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertTrue(logs.any { it.startsWith("gokt: go.mod was rewritten") }, logs.joinToString("\n"))
        logs.clear()
        cacheBinder(mod, script, cache, logs).bind(listOf("example.com/app/p"))
        assertEquals(1, calls(counter), "the key of the rewritten go.mod hits")
        assertEquals(listOf("gokt: bind cache hit example.com/app/p"), logs)
    }

    @Test
    fun `a failing bind leaves no cache entry and says why, so does a bind that writes no file`() {
        val dir = tempDir()
        val counter = join(dir, "calls")
        val failing = join(dir, "bin", "failing")
        write(failing, "#!/bin/sh\necho call >> '$counter'\necho 'go: no required module provides package example.com/missing' >&2\nexit 1\n")
        chmod(failing, go.os.FileMode("755".toInt(8)))
        val mod = appModule(dir)
        val cache = join(dir, "cache")
        val e = assertFailsWith<BindProblem> { cacheBinder(mod, failing, cache, ArrayList()).bind(listOf("example.com/missing")) }
        assertTrue(e.message!!.contains("go: no required module provides package example.com/missing"), e.message)
        assertEquals(1, calls(counter))
        assertEquals(emptyList<String>(), relativeFiles(cache))

        val silent = join(dir, "bin", "silent")
        write(silent, "#!/bin/sh\nexit 0\n")
        chmod(silent, go.os.FileMode("755".toInt(8)))
        assertFailsWith<BindProblem> { cacheBinder(mod, silent, cache, ArrayList()).bind(listOf("net/http")) }
        assertEquals(emptyList<String>(), relativeFiles(cache))
    }

    @Test
    fun `the cache directory and the returned paths are deterministic`() {
        val dir = tempDir()
        val script = fakeBind(dir, join(dir, "calls"))
        val mod = appModule(dir)
        val a = cacheBinder(mod, script, join(dir, "a"), ArrayList()).bind(listOf("net/http", "encoding/json"))
        val b = cacheBinder(mod, script, join(dir, "b"), ArrayList()).bind(listOf("encoding/json", "net/http"))
        assertEquals(listOf("encoding_json.json", "net_http.json"), a.map { go.path.filepath.base(it) })
        assertEquals(a.map { go.path.filepath.base(it) }, b.map { go.path.filepath.base(it) })
        assertEquals(relativeFiles(join(dir, "a")), relativeFiles(join(dir, "b")))
        assertEquals(2, relativeFiles(join(dir, "a")).size)
        assertFalse(relativeFiles(join(dir, "a")).any { it.contains("tmp-") }, "temporary directories are removed")
    }

    @Test
    fun `editing a file of a local replace target, or GOFLAGS, GOTOOLCHAIN or GOPROXY, is a miss (P-04, Q36)`() {
        val dir = tempDir()
        val counter = join(dir, "calls")
        val script = fakeBind(dir, counter)
        write(join(dir, "local", "a.go"), "package local\n")
        // no require of example.com/local: the listing would have to add one, so the package has no closure key and is keyed by go.mod and the replaced files
        val mod = appModule(dir, "module example.com/app\n\ngo 1.26\n\nreplace example.com/local => ../local\n\nreplace example.com/other v1.0.0 => example.org/fork v1.0.1\n")
        val cache = join(dir, "cache")
        fun bind(env: List<String>): List<String> = cacheBinder(mod, script, cache, ArrayList(), env = env).bind(listOf("example.com/local"))
        bind(emptyList())
        assertEquals(1, calls(counter))
        bind(emptyList())
        assertEquals(1, calls(counter), "nothing changed: a hit")

        write(join(dir, "local", "a.go"), "package local\n\nfunc F() {}\n")
        bind(emptyList())
        assertEquals(2, calls(counter), "an edit of the replaced module must miss")
        write(join(dir, "local", "b.go"), "package local\n")
        bind(emptyList())
        assertEquals(3, calls(counter), "a new file in the replaced module must miss")

        // GOPROXY=off is the base of these tests: another proxy that is no network one
        val envs = listOf("GOFLAGS=-mod=vendor", "GOTOOLCHAIN=go1.26.0", "GOPROXY=file:///nonexistent-gokt-proxy")
        for (i in envs.indices) {
            bind(listOf(envs[i]))
            assertEquals(4 + i, calls(counter), "${envs[i]} must miss")
            bind(listOf(envs[i]))
            assertEquals(4 + i, calls(counter), "${envs[i]} again is a hit")
        }
        bind(listOf("HOME=/x", "GOWORK=off"))
        assertEquals(6, calls(counter), "variables that are not in the key do not miss")
    }

    @Test
    fun `two projects whose package has the same closure share the entry, another closure or the main module's package does not (P-183)`() {
        val tmp = tempDir()
        closureFixture(tmp)
        val counter = join(tmp, "calls")
        val script = fakeBind(tmp, counter)
        val shared = join(tmp, "shared")
        val logs = ArrayList<String>()
        val a = join(tmp, "a")
        val b = join(tmp, "ws", "b")
        val first = cacheBinder(a, script, shared, logs).bind(listOf("example.com/dep/x", "strings"))
        assertEquals(1, calls(counter))
        logs.clear()
        val second = cacheBinder(b, script, shared, logs).bind(listOf("strings", "example.com/dep/x"))
        assertEquals(1, calls(counter), "the second project reads the entries of the first")
        assertEquals(listOf("gokt: bind cache hit strings", "gokt: bind cache hit example.com/dep/x"), logs)
        assertEquals(first, second)

        // a's own package is keyed by its go.mod: b does not read it, a does
        cacheBinder(a, script, shared, ArrayList()).bind(listOf("example.com/a/own"))
        assertEquals(2, calls(counter))
        cacheBinder(a, script, shared, ArrayList()).bind(listOf("example.com/a/own"))
        assertEquals(2, calls(counter), "its own project hits")

        // another content of a module of the closure: another entry
        write(join(tmp, "dep", "y", "y.go"), "package y\n\ntype T string\n")
        logs.clear()
        cacheBinder(b, script, shared, logs).bind(listOf("example.com/dep/x"))
        assertEquals(3, calls(counter), "another closure must miss")
        assertEquals(listOf("gokt: bind cache miss example.com/dep/x"), logs)
    }

    // ---------------------------------------------------------------- the identity of gokt-bind (P-759)

    /** A git command in [dir] with a fixed identity (`-c`), so that the test needs no git configuration of its own. */
    private fun git(dir: String, args: List<String>) {
        val r = runTool(dir, "git", listOf("-c", "user.name=gokt test", "-c", "user.email=test@example.com", "-c", "commit.gpgsign=false") + args, environ())
        if (r.exit != 0) throw GoktException("git ${args.joinToString(" ")} in $dir: ${r.stderr}${r.stdout}")
    }

    /** The binder identity of the bind/ checkout [bind], built in a new work directory (so gokt-bind is built, not reused). */
    private fun identityOf(bind: String): String =
        GoBinder(tempDir(), tempDir(), tempDir(), true, emptyList(), emptyList(), emptyList(), offline + listOf("GOKT_BIND=", "GOKT_BIND_DIR=$bind"), null, emptyList(), { _ -> }).binderIdentity()

    @Test
    fun `two builds of gokt-bind in a repository with another git state have the same binder identity (P-759)`() {
        // a repository of its own: a copy of bind/ in a temporary directory, never the checkout under test
        val repo = tempDir()
        val bind = join(repo, "bind")
        val copied = runTool("", "cp", listOf("-R", findUp("bind"), bind), environ())
        assertEquals(0, copied.exit, copied.stderr)
        writeText(join(repo, "README.md"), "first\n")
        git(repo, listOf("init", "-q"))
        git(repo, listOf("add", "-A"))
        git(repo, listOf("commit", "-q", "-m", "one"))
        val first = identityOf(bind)
        assertNotEquals("unresolved", first)
        // another git state: a new commit, a change of a tracked file and an untracked file, all outside bind/ (its sources do not change)
        writeText(join(repo, "README.md"), "second\n")
        git(repo, listOf("commit", "-q", "-am", "two"))
        writeText(join(repo, "NOTES.txt"), "untracked\n")
        assertEquals(first, identityOf(bind), "the git state must not change the binder")
    }

    // ---------------------------------------------------------------- the stubs for the IDE of the required modules (P-435)

    /** A fake `gokt-bind` that writes a bind JSON with a path and a name per package (so that stubs are generated). */
    private fun stubBind(dir: String): String {
        val script = join(dir, "bin", "gokt-bind")
        write(
            script,
            "#!/bin/sh\nout=\"\"\nwhile [ \$# -gt 0 ]; do\n  case \"\$1\" in\n    -dir) shift ;;\n    -out) out=\"\$2\"; shift ;;\n    -tags) shift ;;\n" +
                "    -*) ;;\n    *) printf '{\"schemaVersion\":1,\"path\":\"%s\",\"name\":\"p\"}\\n' \"\$1\" > \"\$out/\$(echo \"\$1\" | tr / _).json\" ;;\n  esac\n  shift\ndone\n",
        )
        chmod(script, go.os.FileMode("755".toInt(8)))
        return script
    }

    private fun goPackage(dir: String, path: String, name: String = path.substringAfterLast("/")) = write(join(dir, path, "$name.go"), "package $name\n\nfunc F() {}\n")

    /** `example.com/dep` (root, `a`, `b`, a deeper `a/deep`, `internal/i`, `testdata/t`, `example/e`, `cmd/tool` and `m`, a main package), required directly, and `example.com/ind` required `// indirect`. */
    private fun ideFixture(dir: String): String {
        write(join(dir, "dep", "go.mod"), "module example.com/dep\n\ngo 1.26\n")
        write(join(dir, "dep", "dep.go"), "package dep\n\nfunc F() {}\n")
        for (p in listOf("a", "b", "a/deep", "internal/i", "testdata/t", "example/e", "examples/f", "cmd/tool")) goPackage(join(dir, "dep"), p)
        write(join(dir, "dep", "m", "m.go"), "package main\n\nfunc main() {}\n")
        write(join(dir, "ind", "go.mod"), "module example.com/ind\n\ngo 1.26\n")
        write(join(dir, "ind", "ind.go"), "package ind\n\nfunc F() {}\n")
        val mod = join(dir, "app")
        write(
            join(mod, "go.mod"),
            "module example.com/app\n\ngo 1.26\n\nrequire (\n\texample.com/dep v0.0.0\n\texample.com/ind v0.0.0 // indirect\n)\n\nreplace example.com/dep => ../dep\n\nreplace example.com/ind => ../ind\n",
        )
        return mod
    }

    private fun ideBinder(mod: String, script: String, ide: IdeStubs?, logs: MutableList<String>): GoBinder =
        GoBinder(mod, join(mod, "build", "gokt"), join(mod, "build", "gokt", "cache"), true, emptyList(), emptyList(), emptyList(), offline + listOf("GOKT_BIND=$script"), "go1.27.2", emptyList(), { line -> logs.add(line) }, ide)

    @Test
    fun `the root and first-level packages of a direct requirement are stubbed without an import, indirect modules, internal, testdata, examples, cmd and main are not (P-435)`() {
        val dir = tempDir()
        val mod = ideFixture(dir)
        val out = join(dir, "out")
        val logs = ArrayList<String>()
        val files = ideBinder(mod, stubBind(dir), IdeStubs(emptyList()), logs).stubsFor(BindRequest(emptyList(), emptyList()), out, emptyList(), true)
        assertEquals(emptyList<String>(), files, "nothing is part of a compile")
        assertEquals(listOf("go/example.com/dep.kt", "go/example.com/dep/a.kt", "go/example.com/dep/b.kt"), relativeFiles(out).filter { it.endsWith(".kt") }, logs.joinToString("\n"))
    }

    @Test
    fun `the IDE's packages are written only for the IDE and the compile's files are the same bytes with and without them (P-435)`() {
        val dir = tempDir()
        val mod = ideFixture(dir)
        val script = stubBind(dir)
        val request = BindRequest(listOf("example.com/dep/a"), emptyList())
        val plain = join(dir, "plain")
        val withIde = join(dir, "ide")
        val plainFiles = ideBinder(mod, script, null, ArrayList()).stubsFor(request, plain, emptyList(), true)
        val ideFiles = ideBinder(mod, script, IdeStubs(emptyList()), ArrayList()).stubsFor(request, withIde, emptyList(), true)
        assertEquals(listOf("go/example.com/dep/a.kt"), plainFiles.map { relSlash(plain, it) })
        assertEquals(plainFiles.map { relSlash(plain, it) }, ideFiles.map { relSlash(withIde, it) }, "what a compile is given")
        assertEquals(readText(plainFiles[0]), readText(ideFiles[0]))
        assertEquals(listOf("go/example.com/dep.kt", "go/example.com/dep/a.kt", "go/example.com/dep/b.kt"), relativeFiles(withIde).filter { it.endsWith(".kt") })
        assertEquals(listOf("go/example.com/dep/a.kt"), relativeFiles(plain).filter { it.endsWith(".kt") })
        // not asked for the IDE (the compile's own stubs directory): none
        val compile = join(dir, "compile")
        ideBinder(mod, script, IdeStubs(emptyList()), ArrayList()).stubsFor(request, compile)
        assertEquals(listOf("go/example.com/dep/a.kt"), relativeFiles(compile).filter { it.endsWith(".kt") })
        // turned off again: the IDE's files are removed
        ideBinder(mod, script, null, ArrayList()).stubsFor(request, withIde, emptyList(), true)
        assertEquals(listOf("go/example.com/dep/a.kt"), relativeFiles(withIde).filter { it.endsWith(".kt") })
    }

    @Test
    fun `a module of the skip list, one over the cap and one that is not in the module cache are not (all) stubbed, with a note, and never fail (P-435)`() {
        val dir = tempDir()
        val mod = ideFixture(dir)
        val script = stubBind(dir)
        val skipped = join(dir, "skipped")
        ideBinder(mod, script, IdeStubs(listOf("example.com/dep")), ArrayList()).stubsFor(BindRequest(emptyList(), emptyList()), skipped, emptyList(), true)
        assertEquals(emptyList<String>(), relativeFiles(skipped).filter { it.endsWith(".kt") })

        val capped = join(dir, "capped")
        val logs = ArrayList<String>()
        ideBinder(mod, script, IdeStubs(emptyList(), 2), logs).stubsFor(BindRequest(emptyList(), emptyList()), capped, emptyList(), true)
        assertEquals(listOf("go/example.com/dep.kt"), relativeFiles(capped).filter { it.endsWith(".kt") })
        assertEquals(listOf("gokt: IDE stubs of example.com/dep: 3 packages are over the limit of 2, only the root package is stubbed (bind.extra names more)"), logs)

        // a requirement that is not downloaded (offline): a note, the others are stubbed
        write(join(mod, "go.mod"), readText(join(mod, "go.mod")).replace("example.com/ind v0.0.0 // indirect", "example.com/ind v0.0.0 // indirect\n\texample.org/gone v1.0.0"))
        val offline = join(dir, "offline")
        val again = ArrayList<String>()
        ideBinder(mod, script, IdeStubs(emptyList()), again).stubsFor(BindRequest(emptyList(), emptyList()), offline, emptyList(), true)
        assertEquals(3, relativeFiles(offline).count { it.endsWith(".kt") })
        assertTrue(again.any { it.contains("IDE stubs of example.org/gone skipped") || it.contains("IDE stubs skipped") }, again.joinToString("\n"))
    }

    @Test
    fun `the selection takes the root and the first level, drops internal, testdata, vendor, examples, cmd, main packages and underscore names, and caps (P-435)`() {
        fun c(vararg p: String) = p.map { IdeCandidate(it, it.substringAfterLast("/")) }
        val m = "example.com/m"
        val all = c(m, "$m/a", "$m/b", "$m/a/deep", "$m/internal", "$m/testdata", "$m/vendor", "$m/example", "$m/examples", "$m/cmd", "$m/_x") + listOf(IdeCandidate("$m/tool", "main"), IdeCandidate("other.com/x", "x"))
        assertEquals(listOf(m, "$m/a", "$m/b"), idePackageSelection(m, all, 40).packages)
        assertEquals(null, idePackageSelection(m, all, 3).note)
        val over = idePackageSelection(m, all, 2)
        assertEquals(listOf(m), over.packages)
        assertEquals("3 packages are over the limit of 2, only the root package is stubbed (bind.extra names more)", over.note)
        assertEquals(emptyList<String>(), idePackageSelection(m, c("$m/a", "$m/b", "$m/c"), 2).packages, "over the cap and no root package")
    }
}
