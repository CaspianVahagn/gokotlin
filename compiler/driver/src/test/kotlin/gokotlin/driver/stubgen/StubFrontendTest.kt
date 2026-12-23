package gokotlin.driver.stubgen

import gokotlin.driver.NativeStubs
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import gokotlin.frontend.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * S5-04 acceptance: the stubs of the S5-01 package set (the golden bind JSON of `bind/testdata/go1.27`) compile in the frontend with zero errors. P-260: the stubs are the
 * native `gokt`'s ([NativeStubs.generate], its hidden `stub-gen`), the only stub generator.
 */
class StubFrontendTest {
    private fun repoRoot(): Path {
        var d: Path? = Path.of("").toAbsolutePath()
        while (d != null && !Files.exists(d.resolve("settings.gradle.kts"))) d = d.parent
        return d ?: error("repository root not found")
    }

    private val golden: Path get() = repoRoot().resolve("bind/testdata/go1.27")

    private fun jsonFiles(): List<Path> = Files.list(golden).use { s -> s.filter { it.fileName.toString().endsWith(".json") }.toList() }.sorted()

    @Test fun `stubs of fmt strings io context net-http encoding-json and uuid compile with zero errors`(@TempDir dir: Path) {
        val json = jsonFiles()
        assertEquals(
            listOf("context.json", "encoding_json.json", "fmt.json", "github.com_google_uuid.json", "io.json", "net_http.json", "strings.json"),
            json.map { it.fileName.toString() },
        )
        val stubs = NativeStubs.generate(json, dir.resolve("bindings")).files
        assertTrue(stubs.size >= 7, "one file per package: $stubs")
        val user = dir.resolve("use.kt")
        Files.writeString(user, """
            import go.fmt.*
            import go.net.http.*
            import go.io.*
            import go.github.com.google.uuid.*

            fun main() {
                println(sprint(1, "a"))
                val u = newString()
                println(u)
                println(statusText(404))
            }
        """.trimIndent() + "\n")
        val result = FrontendBridge.analyze(listOf(user), FrontendOptions(root = dir, stubSources = stubs))
        val errors = result.diagnostics.filter { it.severity == Severity.ERROR }
        assertTrue(result is FrontendResult.Success && errors.isEmpty(), "frontend errors:\n" + errors.take(40).joinToString("\n") { it.render() })
        val warnings = result.diagnostics.filter { it.severity == Severity.WARNING && it.file?.startsWith("<stdlib>/") != true }
        assertTrue(warnings.isEmpty(), "warnings in the stubs:\n" + warnings.take(20).joinToString("\n") { it.render() })
    }

    /** Shapes that the real package set does not have: generics, embedding with promotion, overrides, shadowed standard names, named function types, constants. */
    @Test fun `stubs of generics, embedding, overrides, shadowing and constants compile with zero errors`(@TempDir dir: Path) {
        val json = """
        {"schemaVersion":1,"path":"syn","name":"syn","module":"example.com/syn","moduleVersion":"v1.0.0","goVersion":"go1.27",
         "types":[
          {"name":"Int","kind":"struct","fields":[{"name":"V","type":{"kind":"basic","name":"int"},"embedded":false}],
           "methods":[{"name":"Cmp","pointerRecv":true,"variadic":false,"params":[{"name":"y","type":{"kind":"pointer","elem":{"kind":"named","name":"Int","pkg":"syn"}}}],"results":[{"name":"","type":{"kind":"basic","name":"int"}}]}]},
          {"name":"Reader","kind":"interface","underlying":{"kind":"interface"},
           "methods":[{"name":"Read","pointerRecv":false,"variadic":false,"params":[{"name":"p","type":{"kind":"slice","elem":{"kind":"basic","name":"byte"}}}],"results":[{"name":"n","type":{"kind":"basic","name":"int"}},{"name":"err","type":{"kind":"named","name":"error"}}]}]},
          {"name":"Closer","kind":"interface","underlying":{"kind":"interface"},
           "methods":[{"name":"Close","pointerRecv":false,"variadic":false,"results":[{"name":"","type":{"kind":"named","name":"error"}}]}]},
          {"name":"ReadCloser","kind":"interface","underlying":{"kind":"interface"},
           "methods":[{"name":"Close","pointerRecv":false,"variadic":false,"results":[{"name":"","type":{"kind":"named","name":"error"}}]},
                      {"name":"Read","pointerRecv":false,"variadic":false,"params":[{"name":"p","type":{"kind":"slice","elem":{"kind":"basic","name":"byte"}}}],"results":[{"name":"n","type":{"kind":"basic","name":"int"}},{"name":"err","type":{"kind":"named","name":"error"}}]}],
           "implements":[{"iface":"syn.Closer","viaPointer":false},{"iface":"syn.Reader","viaPointer":false}]},
          {"name":"Base","kind":"struct","fields":[{"name":"ID","type":{"kind":"basic","name":"int"},"embedded":false}],
           "methods":[{"name":"Close","pointerRecv":true,"variadic":false,"results":[{"name":"","type":{"kind":"named","name":"error"}}]},
                      {"name":"Read","pointerRecv":true,"variadic":false,"params":[{"name":"p","type":{"kind":"slice","elem":{"kind":"basic","name":"byte"}}}],"results":[{"name":"n","type":{"kind":"basic","name":"int"}},{"name":"err","type":{"kind":"named","name":"error"}}]}]},
          {"name":"File","kind":"struct","fields":[{"name":"Base","type":{"kind":"pointer","elem":{"kind":"named","name":"Base","pkg":"syn"}},"embedded":true},{"name":"Out","type":{"kind":"chan","dir":"send","elem":{"kind":"struct"}},"embedded":false},
                                              {"name":"Hook","type":{"kind":"func","params":[{"name":"","type":{"kind":"named","name":"Reader","pkg":"syn"}}],"results":[{"name":"","type":{"kind":"named","name":"error"}}]},"embedded":false}],
           "implements":[{"iface":"syn.Closer","viaPointer":true},{"iface":"syn.ReadCloser","viaPointer":true},{"iface":"syn.Reader","viaPointer":true}]},
          {"name":"Box","kind":"struct","typeParams":[{"name":"T","constraint":{"kind":"named","name":"any"}}],"fields":[{"name":"V","type":{"kind":"typeparam","name":"T"},"embedded":false}],
           "methods":[{"name":"Get","pointerRecv":true,"variadic":false,"results":[{"name":"","type":{"kind":"typeparam","name":"T"}}]}]},
          {"name":"Handler","kind":"named","underlying":{"kind":"func","params":[{"name":"","type":{"kind":"basic","name":"string"}}],"results":[{"name":"","type":{"kind":"basic","name":"int"}},{"name":"","type":{"kind":"named","name":"error"}}]}},
          {"name":"Mode","kind":"named","underlying":{"kind":"basic","name":"int"}},
          {"name":"Alias","kind":"alias","underlying":{"kind":"named","name":"Box","pkg":"syn","args":[{"kind":"basic","name":"int"}]}}
         ],
         "funcs":[
          {"name":"Cancel","variadic":false,"results":[{"name":"","type":{"kind":"named","name":"Handler","pkg":"syn"}},{"name":"","type":{"kind":"named","name":"Time","pkg":"time"}}]},
          {"name":"First","variadic":false,"typeParams":[{"name":"T","constraint":{"kind":"named","name":"Closer","pkg":"syn"}}],"params":[{"name":"xs","type":{"kind":"slice","elem":{"kind":"typeparam","name":"T"}}}],"results":[{"name":"","type":{"kind":"typeparam","name":"T"}}]},
          {"name":"Logf","variadic":true,"params":[{"name":"format","type":{"kind":"basic","name":"string"}},{"name":"args","type":{"kind":"slice","elem":{"kind":"named","name":"any"}}}]},
          {"name":"Exchange","variadic":false,"params":[{"name":"m","type":{"kind":"map","key":{"kind":"basic","name":"string"},"elem":{"kind":"slice","elem":{"kind":"pointer","elem":{"kind":"named","name":"Int","pkg":"syn"}}}}}],"results":[{"name":"","type":{"kind":"named","name":"Int","pkg":"syn"}},{"name":"","type":{"kind":"named","name":"error"}}]}
         ],
         "values":[
          {"name":"Max","kind":"const","type":{"kind":"basic","name":"untyped int"},"constValue":"4294967296"},
          {"name":"Greeting","kind":"const","type":{"kind":"basic","name":"untyped string"},"constValue":"\"a b \\u00e9\""},
          {"name":"ModeFast","kind":"const","type":{"kind":"named","name":"Mode","pkg":"syn"},"constValue":"1"},
          {"name":"KeyUp","kind":"const","type":{"kind":"basic","name":"rune"},"constValue":"1114113"},
          {"name":"Default","kind":"var","type":{"kind":"pointer","elem":{"kind":"named","name":"Box","pkg":"syn","args":[{"kind":"basic","name":"string"}]}}}
         ]}
        """.trimIndent()
        val bindJson = dir.resolve("syn.json")
        Files.writeString(bindJson, json)
        val stubs = NativeStubs.generate(listOf(bindJson), dir.resolve("bindings")).files
        val user = dir.resolve("use.kt")
        Files.writeString(user, "import go.syn.*\n\nfun main() {\n    val f = File()\n    println(f.id)\n    println(Max)\n    val rc: ReadCloser = f\n    println(rc)\n    val c: Char = KeyUp\n    println(when (c) { KeyUp -> c.code; else -> 0 })\n}\n")
        val result = FrontendBridge.analyze(listOf(user), FrontendOptions(root = dir, stubSources = stubs))
        val errors = result.diagnostics.filter { it.severity == Severity.ERROR }
        assertTrue(result is FrontendResult.Success && errors.isEmpty(), "frontend errors:\n" + errors.take(40).joinToString("\n") { it.render() } + "\n" + stubs.joinToString("\n") { Files.readString(it) })
    }

    /**
     * P-441: a Go package with a declaration that has no Kotlin form still has a stub that compiles: the inline twins with lambdas (a `typealias` too, NG-012), a generic method (NG-008)
     * and a type parameter that the bind data does not declare.
     */
    @Test fun `the stub of a package with declarations that cannot be mapped compiles with zero errors (P-441)`(@TempDir dir: Path) {
        val error = """{"name":"","type":{"kind":"named","name":"error"}}"""
        val tp = """{"kind":"typeparam","name":"Int"}"""
        val json = """
        {"schemaVersion":1,"path":"syn","name":"syn","module":"example.com/syn","moduleVersion":"v1.0.0","goVersion":"go1.27",
         "types":[
          {"name":"Handler","kind":"named","underlying":{"kind":"func","params":[{"name":"m","type":{"kind":"basic","name":"string"}}]}},
          {"name":"Js","kind":"interface","underlying":{"kind":"interface"},"methods":[{"name":"Sub","params":[{"name":"cb","type":{"kind":"named","name":"Handler","pkg":"syn"}}],"results":[{"name":"","type":{"kind":"slice","elem":{"kind":"basic","name":"uint32"}}},$error]}]},
          {"name":"Bus","kind":"interface","underlying":{"kind":"interface"},"typeParams":[{"name":"T","constraint":{"kind":"named","name":"any"}}],
           "methods":[{"name":"Stop","results":[$error]},{"name":"Sub","params":[{"name":"cb","type":{"kind":"named","name":"Handler","pkg":"syn"}},{"name":"f","type":{"kind":"func","params":[{"name":"","type":{"kind":"typeparam","name":"T"}}]}}],"results":[{"name":"","type":{"kind":"typeparam","name":"T"}},$error]}]},
          {"name":"Rand","kind":"struct","methods":[
            {"name":"N","pointerRecv":true,"typeParams":[{"name":"Int","constraint":{"kind":"named","name":"intType","pkg":"syn"}}],"params":[{"name":"n","type":$tp}],"results":[{"name":"","type":$tp}]},
            {"name":"Odd","pointerRecv":true,"params":[{"name":"n","type":$tp}],"results":[{"name":"","type":$tp}]},
            {"name":"One","pointerRecv":true,"results":[{"name":"","type":{"kind":"basic","name":"int"}}]}]}],
         "funcs":[{"name":"N","params":[{"name":"n","type":$tp}],"typeParams":[{"name":"Int","constraint":{"kind":"named","name":"intType","pkg":"syn"}}]}],
         "values":[]}
        """.trimIndent()
        val bindJson = dir.resolve("syn.json")
        Files.writeString(bindJson, json)
        val stubs = NativeStubs.generate(listOf(bindJson), dir.resolve("bindings")).files
        val user = dir.resolve("use.kt")
        Files.writeString(user, "import go.syn.*\n\nfun main() {\n    println(Rand().one())\n}\n")
        val result = FrontendBridge.analyze(listOf(user), FrontendOptions(root = dir, stubSources = stubs))
        assertTrue(result is FrontendResult.Success, result.diagnostics.joinToString("\n") { it.render() })
        assertEquals(emptyList<String>(), result.diagnostics.filter { it.file?.startsWith("<stdlib>/") != true }.map { it.render() })
    }

    /** The driver passes the stubs to the frontend and generates no Go for them; a program that does not call Go yet compiles as before (the calls are S5-07). */
    @Test fun `the driver compiles a program next to the stubs and writes no Go for them`(@TempDir dir: Path) {
        val stubs = NativeStubs.generate(jsonFiles(), dir.resolve("bindings")).files
        val src = dir.resolve("hello.kt")
        Files.writeString(src, "import go.strings.*\n\nfun main() {\n    println(\"hi\")\n}\n")
        val r = gokotlin.driver.Driver.compile(listOf(src), dir.resolve("out"), dir, stubs = stubs)
        assertEquals(0, r.exitCode, r.diagnostics.toString() + (r.internalError ?: ""))
        assertEquals(listOf("hello.go"), r.files.map { it.fileName.toString() })
    }
}
