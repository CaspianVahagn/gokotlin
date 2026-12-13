package gokotlin.driver

import gokotlin.frontend.ExtSources
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/**
 * P-260: the Go binding stubs of the driver tests come from the native `gokt` of this checkout (`GOKT_NATIVE`, the Gradle task `nativeGokt`), the only binder and stub
 * generator since the JVM's `GoBindings` and `stubgen` went:
 * - [stubsFor]: its hidden `bind-stubs` for loose sources, in a scratch module (an empty `go.mod`: the standard library only, offline), with the bind module of the checkout
 *   (`GOKT_BIND_DIR`) and the extension sources of the test class path; what `GoBindings(bind, work).stubsFor(case, sources)` did;
 * - [generate]: its hidden `stub-gen`, the stub generator alone on bind JSON files (no `go list`, no `gokt-bind`).
 */
class NativeStubs(private val work: Path) {
    /** Bind the packages that the API of the imported ones names, one level deep (P-19), unless `GOKT_BIND_TRANSITIVE=0`: the default of a build. */
    private val transitive = System.getenv("GOKT_BIND_TRANSITIVE") != "0"

    /** The stub files of [sources] in `<work>/bindings/<case>` (the Go packages' stubs, then the extension sources); empty when they name no Go package. */
    fun stubsFor(case: String, sources: List<Path>): List<Path> = synchronized(NativeStubs::class.java) {
        val module = Files.createDirectories(work.resolve("module"))
        val goMod = module.resolve("go.mod")
        if (!Files.isRegularFile(goMod) || Files.readString(goMod) != LOOSE_MODULE) Files.writeString(goMod, LOOSE_MODULE)
        val args = listOf("bind-stubs", "--dir", module.toString(), "--out", work.resolve("bindings").resolve(case).toString(), "--cache", work.resolve("cache").toString(),
            "--work", work.toString(), "--classpath", extClasspath()) + (if (transitive) listOf("--transitive") else emptyList()) + sources.map { it.toAbsolutePath().toString() }
        val r = run(args)
        check(r.code == 0) { "gokt bind-stubs failed (exit ${r.code}) for $case:\n${r.err}" }
        r.out.lines().filter { it.isNotEmpty() }.map { Path.of(it) }
    }

    /** What [generate] wrote and said. */
    class Generated(val files: List<Path>, val warnings: List<String>)

    companion object {
        /** The scratch module of loose sources (the native `gokt`'s `LOOSE_MODULE`). */
        const val LOOSE_MODULE = "module goldencase\n\ngo 1.26\n"

        private val repo: Path = Path.of("../..").toAbsolutePath().normalize()

        private class Run(val code: Int, val out: String, val err: String)

        private fun native(): String = System.getenv("GOKT_NATIVE")?.takeIf { it.isNotBlank() }
            ?: error("GOKT_NATIVE is not set: the driver tests take their Go binding stubs from the native gokt of this checkout (./gradlew nativeGokt, P-260)")

        private fun run(args: List<String>): Run {
            val pb = ProcessBuilder(listOf(native(), "--plain") + args)
            pb.environment().remove("GOKT_BIND")
            pb.environment()["GOKT_BIND_DIR"] = repo.resolve("bind").toString()
            val p = pb.start()
            p.outputStream.close()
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

        /**
         * The stubs of the bind JSON [files] written below [out] (`<out>/go/net/http.kt`; an unchanged stub is not written again, stale ones are removed), sorted, and the
         * `bind.nonNull` warnings for [nonNull]. [qualifiers] are the Go packages that a source imports as a qualifier (P-303: only they get the `package` object and
         * `@qualifier.kt`). A bind file that cannot be read fails with the native `gokt`'s message.
         */
        fun generate(files: List<Path>, out: Path, nonNull: List<String> = emptyList(), qualifiers: List<String> = emptyList()): Generated {
            val args = listOf("stub-gen", "--out", out.toAbsolutePath().toString()) + (if (nonNull.isEmpty()) emptyList() else listOf("--non-null", nonNull.joinToString(","))) +
                (if (qualifiers.isEmpty()) emptyList() else listOf("--qualifiers", qualifiers.joinToString(","))) + files.map { it.toAbsolutePath().toString() }
            val r = run(args)
            check(r.code == 0) { "gokt stub-gen failed (exit ${r.code}):\n${r.err}" }
            val lines = r.out.lines().filter { it.isNotEmpty() }
            return Generated(lines.filter { it.startsWith("file ") }.map { Path.of(it.removePrefix("file ")) }, lines.filter { it.startsWith("warning ") }.map { it.removePrefix("warning ") })
        }

        /** `gokt stub-gen` of bind JSON texts that fails: its exit code and message. */
        fun refusal(json: String, dir: Path): Pair<Int, String> {
            val f = Files.createDirectories(dir).resolve("refused.json").also { Files.writeString(it, json) }
            val r = run(listOf("stub-gen", "--out", dir.resolve("out").toString(), f.toString()))
            return r.code to r.err
        }
    }
}
