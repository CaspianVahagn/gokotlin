package gokotlin.cli

import gokotlin.driver.GoBindings
import gokotlin.driver.ProjectConfig
import gokotlin.frontend.ExtSources
import gokotlin.frontend.SourceNames
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.extension
import kotlin.io.path.name

/**
 * P-253: the native `gokt` binds the Go packages of a build and writes their stubs (launcher/src/main/kotlin/SourceScan.kt, Binding.kt, StubGen.kt); the JVM keeps
 * [SourceNames], [GoBindings] and the stub generator for `gokt-jvm` and the Gradle plugin (until P-252c). This test holds the two together while both exist:
 * - the names that the launcher's lexer reads from a source are the ones of the JVM's parse, for every Kotlin file of the checkout and a set of hard cases;
 * - the stubs are byte-identical for every e2e app, every golden case that names a Go package or an extension, and the launcher itself, and the binding cache entries the
 *   launcher writes are the ones the JVM looks up (same keys: the JVM binds nothing after it).
 */
class NativeBindingTest {
    companion object {
        private val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))
        private lateinit var gokt: Path
        private lateinit var bind: Path

        @BeforeAll
        @JvmStatic
        fun buildTools(@TempDir bin: Path) {
            gokt = bin.resolve("gokt")
            bind = bin.resolve("gokt-bind")
            // through the checkout's go.work (gokt/ needs the rt of the checkout)
            for ((out, pkg) in listOf(gokt to "./gokt", bind to "./bind")) {
                val proc = ProcessBuilder("go", "build", "-o", out.toString(), pkg).directory(repo.toFile()).redirectErrorStream(true).start()
                val text = proc.inputStream.readAllBytes().toString(Charsets.UTF_8)
                check(proc.waitFor() == 0) { "go build $pkg failed:\n$text" }
            }
        }
    }

    private class Run(val code: Int, val out: String, val err: String)

    private fun env(extra: Map<String, String> = emptyMap()): Map<String, String> =
        System.getenv().filterKeys { it !in setOf("GOKT_TAGS", "GOKT_BIND_TRANSITIVE", "GOKT_VERBOSE", "GOWORK", "GOKT_BIND_DIR", "GOKT_BIND", "GOFLAGS") } +
            mapOf("GOKT_BIND" to bind.toString(), "GOKT_EXT_CLASSPATH" to extClasspath()) + extra

    private fun native(dir: Path, env: Map<String, String>, args: List<String>): Run {
        val pb = ProcessBuilder(listOf(gokt.toString(), "--plain") + args).directory(dir.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        return Run(p.waitFor(), out, err.get())
    }

    /** The class path entry that holds `gokotlin-ext/` (the frontend-bridge jar, or its resource directory in a Gradle test run). */
    private fun extClasspath(): String {
        val url = ExtSources::class.java.classLoader.getResource("gokotlin-ext/index.txt") ?: return ""
        return when (url.protocol) {
            "jar" -> Path.of(java.net.URI(url.path.substringBefore("!/"))).toString()
            else -> Path.of(url.toURI()).parent.parent.toString()
        }
    }

    // ---------------------------------------------------------------- the names of the sources

    private fun hex(s: String) = s.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }

    /** What `gokt source-names` prints for one file, from the JVM's parse. */
    private fun jvmLines(text: String): List<String> {
        val n = SourceNames.of(text)
        val out = ArrayList<String>()
        for (i in n.imports) out += "import ${i.names.joinToString(".")} ${i.line}:${i.column} alias=${i.alias ?: "-"} all=${i.allUnder}"
        for (q in n.qualified) out += "qualified ${q.names.joinToString(".")} ${q.line}:${q.column}"
        for (a in n.fileAnnotations) {
            val args = a.arguments.joinToString(" ") { "${it.name ?: "-"}=${it.string?.let(::hex) ?: "-"}" }
            out += "annotation ${a.type.joinToString(".")} ${a.line}:${a.column} $args".trimEnd()
        }
        return out
    }

    private fun nativeLines(files: List<Path>, tmp: Path): Map<Path, List<String>> {
        val out = LinkedHashMap<Path, MutableList<String>>()
        for (batch in files.chunked(200)) {
            val r = native(tmp, env(), listOf("source-names") + batch.map { it.toString() })
            assertEquals(0, r.code, r.err)
            var current: MutableList<String>? = null
            for (line in r.out.lines()) {
                if (line.startsWith("file ")) current = ArrayList<String>().also { out[Path.of(line.removePrefix("file "))] = it }
                else if (line.isNotEmpty()) current!! += line
            }
        }
        return out
    }

    private val hardCases = listOf(
        "import go.net.http\nimport go.fmt as f\nimport go.os.*\nimport `go`.`io`.Reader\n",
        "@file:GoBlankImport(\"embed\")\n@file:[GoBlankImport(path = \"net/http/pprof\") Suppress(\"x\")]\npackage a.b\n\nimport gokotlin.GoBlankImport as Blank\n",
        "@file:gokotlin.GoBlankImport(\"x\\u00e9\\n\\\"\\\$\")\nfun main() { go.fmt.println(\"go.os.exit\") }\n",
        "fun go.net.http.Request.name(): String = \"\"\nval go.os.File.size get() = 0\nfun <T> go.sync.Map.load(k: T) = 0\n",
        "val s = \"\"\"go.os.exit ${'$'}{go.fmt.sprint(1)} ${'$'}go\"\"\"\nval t = \"${'$'}{ \"${'$'}{go.strings.toUpper(\"a\")}\" }\"\n",
        "/* go.os.exit /* nested go.fmt */ go.io */ val x = go.math.maxInt64 // go.time.now\n",
        "val a = x.go.fmt\nval b = x?.go.fmt\nval c = ::go\nval d = go?.fmt\nval e = go.fmt?.Stringer\nval f: go.io.Reader? = null\n",
        "val h = 'g'.code + go.unicode.MaxRune\nval r = 1..go.math.maxInt8\nval u = 0..<go.math.maxInt16\nval l = 0x1F_FFL + go.math.e.toLong()\n",
        "class A : go.io.Reader, go.fmt.Stringer { val x: List<go.net.http.Header> = listOf() }\n",
        "﻿#!/usr/bin/env kotlin\nimport go.os.args\nval s = \"😀\" + go.strings.repeat(\"é\", 2) + go.fmt.sprint(\"😀\")\n",
        "fun f() { val go = 1; go.toString(); gokotlin.http.server { } }\n",
        "val x = \"\"\"\n  ${'$'}{ go.fmt.sprint(\"}\") }\n\"\"\"\nval y = go.\n  fmt.\n  sprint(1)\n",
    )

    @Test
    fun `the launcher's names of a source are the JVM's, for every Kotlin file of the checkout and hard cases`(@TempDir tmp: Path) {
        val files = Files.walk(repo).use { s ->
            s.filter { p ->
                p.extension == "kt" && Files.isRegularFile(p) && repo.relativize(p).none { it.name in setOf("build", "gen", ".git", "node_modules", ".gradle", "documentation-static") }
            }.sorted().toList()
        } + hardCases.mapIndexed { i, text -> tmp.resolve("hard$i.kt").also { Files.writeString(it, text) } }
        assertTrue(files.size > 500, "the corpus is the checkout: ${files.size} files")
        val native = nativeLines(files, tmp)
        val differ = files.filter { f -> jvmLines(Files.readString(f)) != (native[f] ?: emptyList<String>()) }
        assertTrue(differ.isEmpty(), "the names differ for ${differ.size} files:\n" + differ.take(5).joinToString("\n") { f ->
            "$f\n  jvm:    ${jvmLines(Files.readString(f))}\n  native: ${native[f]}"
        })
    }

    // ---------------------------------------------------------------- the stubs

    /** A copy of the Go module [dir] (its sources, without gen/ and build/) in [to], the `../` replaces of its go.mod pointing at the original targets. */
    private fun copyModule(dir: Path, to: Path): Path {
        for (p in walk(dir)) {
            val t = to.resolve(dir.relativize(p).toString())
            Files.createDirectories(t.parent)
            Files.copy(p, t)
        }
        val goMod = to.resolve("go.mod")
        val rt = "github.com/CaspianVahagn/gokotlin/rt"
        val text = Files.readString(goMod)
        // the launcher requires rt v0.0.0 without a replace (launcher-sync adds it): the checkout's
        if (rt in text && "replace $rt" !in text) Files.writeString(goMod, text.trimEnd() + "\n\nreplace $rt => ${repo.resolve("rt")}\n")
        Files.writeString(goMod, Files.readString(goMod).lines().joinToString("\n") { line ->
            val arrow = line.indexOf("=> ../")
            if (arrow < 0) line else {
                val target = line.substring(arrow + 3).trim().substringBefore(' ')
                line.substring(0, arrow + 3) + dir.resolve(target).normalize() + line.substring(arrow + 3).trim().removePrefix(target)
            }
        })
        return to
    }

    /** The regular files below [dir], sorted, without the `gen/` and `build/` trees (not entered: a build may be writing there). */
    private fun walk(dir: Path): List<Path> {
        val out = ArrayList<Path>()
        Files.walkFileTree(dir, object : java.nio.file.SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(d: Path, attrs: java.nio.file.attribute.BasicFileAttributes) =
                if (d != dir && d.name in setOf("gen", "build", ".gradle")) java.nio.file.FileVisitResult.SKIP_SUBTREE else java.nio.file.FileVisitResult.CONTINUE
            override fun visitFile(f: Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                if (attrs.isRegularFile) out.add(f)
                return java.nio.file.FileVisitResult.CONTINUE
            }
        })
        return out.sorted()
    }

    private fun kotlinFiles(dir: Path): List<Path> = walk(dir).filter { it.extension == "kt" }

    private fun tree(dir: Path): Map<String, String> = if (!Files.isDirectory(dir)) emptyMap() else Files.walk(dir).use { s ->
        s.filter { Files.isRegularFile(it) }.toList().associate { dir.relativize(it).toString() to Files.readString(it) }
    }

    /**
     * The stubs of [sources] in the module [module], made by the launcher and then by the JVM with the same cache: byte-identical trees, the same lists, and every
     * `bind cache` line of the JVM a hit (the launcher stored the entries under the JVM's keys).
     */
    private fun compare(name: String, module: Path, sources: List<Path>, tmp: Path, transitive: Boolean, extra: List<String>, nonNull: List<String>, tags: List<String>): Boolean {
        val cache = tmp.resolve("cache")
        val outN = tmp.resolve("native/$name")
        val outJ = tmp.resolve("jvm/$name")
        val args = listOf("bind-stubs", "--dir", module.toString(), "--out", outN.toString(), "--cache", cache.toString(), "--work", tmp.resolve("work-n").toString()) +
            (if (transitive) listOf("--transitive") else emptyList()) + listOf("--extra", extra.joinToString(","), "--non-null", nonNull.joinToString(","), "--tags", tags.joinToString(",")) +
            sources.map { it.toString() }
        val r = native(module, env(), args)
        val log = ArrayList<String>()
        val jvmFiles = try {
            GoBindings(repo.resolve("bind"), tmp.resolve("work-j"), module, transitive, { log += "gokt: $it" }, extra, env(mapOf("GOKT_VERBOSE" to "1")), tags, nonNull, cache)
                .let { b -> b.stubsFor("", b.request(sources), outJ) }
        } catch (e: Exception) {
            assertTrue(r.code != 0, "$name: the JVM fails (${e.message}), the launcher does not")
            return false
        }
        assertEquals(0, r.code, "$name: gokt bind-stubs failed: ${r.err}")
        assertEquals(jvmFiles.map { outJ.relativize(it).toString() }, r.out.lines().filter { it.isNotEmpty() }.map { outN.relativize(Path.of(it)).toString() }, "$name: the stub files")
        val n = tree(outN)
        val j = tree(outJ)
        assertEquals(j.keys.sorted(), n.keys.sorted(), "$name: the files")
        for ((k, v) in j) assertEquals(v, n[k], "$name: $k")
        println("NativeBindingTest: $name: ${j.size} stub files identical (${j.values.sumOf { it.length }} chars)")
        assertEquals(log.filter { !it.startsWith("gokt: bind cache ") }, r.err.lines().filter { it.isNotEmpty() }, "$name: the messages")
        assertTrue(log.none { it.startsWith("gokt: bind cache miss") }, "$name: the JVM did not find the launcher's cache entries: ${log.filter { "miss" in it }}")
        return true
    }

    @Test
    fun `the launcher's stubs are the JVM's for the e2e apps and the launcher`(@TempDir tmp: Path) {
        val apps = Files.list(repo.resolve("tests/e2e")).use { s -> s.filter { Files.isRegularFile(it.resolve("go.mod")) }.sorted().toList() } + listOf(repo.resolve("launcher")) // a Path is an Iterable: not `+ path`
        val failed = apps.filterNot { app ->
            val copy = copyModule(app, tmp.resolve("m/${app.name}/${app.name}"))
            val config = ProjectConfig.load(copy)
            compare(app.name, copy, kotlinFiles(copy), tmp, config.bindTransitive ?: true, config.bindExtra, config.bindNonNull, config.buildTags.distinct().sorted())
        }
        println("NativeBindingTest: ${apps.size} modules compared")
        assertEquals(emptyList<Path>(), failed, "both sides fail to bind")
    }

    @Test
    fun `the launcher's stubs are the JVM's for the golden cases that name Go packages`(@TempDir tmp: Path) {
        val module = Files.createDirectories(tmp.resolve("goldencase"))
        Files.writeString(module.resolve("go.mod"), "module goldencase\n\ngo 1.26\n")
        val cases = Files.list(repo.resolve("tests/golden")).use { s -> s.filter { Files.isDirectory(it) }.sorted().toList() }
            .filter { c -> kotlinFiles(c).any { f -> Files.readString(f).let { "go." in it || "gokotlin." in it } } }
        assertTrue(cases.size > 20, "golden cases with Go names: ${cases.size}")
        val failed = cases.filterNot { c -> compare(c.name, module, kotlinFiles(c), tmp, true, emptyList(), emptyList(), emptyList()) }
        println("NativeBindingTest: ${cases.size - failed.size} golden cases compared, ${failed.size} fail to bind on both sides: ${failed.map { it.name }}")
        // a case that names a package that does not exist fails on both sides alike
        assertTrue(failed.size < cases.size / 4, "both sides fail to bind: $failed")
    }
}
