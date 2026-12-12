package gokotlin.cli

import gokotlin.frontend.SourceNames
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.extension
import kotlin.io.path.name

/**
 * P-253: the native `gokt` reads the names of a source with a lexer (launcher/src/main/kotlin/SourceScan.kt) to bind its Go packages; the JVM parses the same source for the
 * layout checks ([SourceNames] in `SourceFacts`: the dependency boundary, `fun main`). This test holds the two together: the names that the launcher's lexer reads are the ones
 * of the JVM's parse, for every Kotlin file of the checkout and a set of hard cases. P-260: the stub half of this test (the two binders and stub generators compared, as
 * NativeBindingTest) went with the JVM binder; the native stubs are tested by compiler/driver/.../stubgen/StubGeneratorTest.kt and the goldens.
 */
class NativeSourceScanTest {
    private val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))

    /** The native gokt of this checkout (the Gradle task `nativeGokt`). */
    private val gokt: String = System.getenv("GOKT_NATIVE") ?: error("GOKT_NATIVE is not set: the cli tests run the native gokt of this checkout")

    private class Run(val code: Int, val out: String, val err: String)

    private fun native(dir: Path, args: List<String>): Run {
        val pb = ProcessBuilder(listOf(gokt, "--plain") + args).directory(dir.toFile())
        val p = pb.start()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        return Run(p.waitFor(), out, err.get())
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
            val r = native(tmp, listOf("source-names") + batch.map { it.toString() })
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
}
