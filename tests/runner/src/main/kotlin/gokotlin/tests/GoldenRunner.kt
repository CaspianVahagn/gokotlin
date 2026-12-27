package gokotlin.tests

import gokotlin.driver.Driver
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Runs golden cases through the flow of spec 07#golden-case-flow-gradlew-goldentest.
 *
 * - [goldenRoot]: directory with the cases; a case is `<name>.kt` or a directory `<name>/` (S8-04: the repository keeps one directory per case); diagnostics and `//line` paths are rendered relative to the case directory (`name.kt:3:5: error: ...`).
 * - [workRoot]: per-case output module `<workRoot>/<case>/` (go.mod + generated `.go`), recreated on every run.
 * - [rtDir]: the local `rt` module, wired in with `require` + `replace` when generated code imports it.
 * - A case with `<name>.test` is a Kotlin test case (P-45): its `_test.go` output is run with `go test -v` instead of `go run`; see [testStage].
 * - A case with `<name>.export` is compiled in export mode (P-37, ADR-0030 #3): an exported overload or a numbered exported name is an error; without the marker the same source builds with the mangled names (the twin case).
 * - A case with `<name>.warn` holds the warnings of a case that compiles (P-293), compared like `.err`; `<name>.vet` holds the `go vet` findings that the case must produce (one substring per
 *   line), for Go that is wrong on purpose and that a warning names.
 * - A case with `<name>.packages` is compiled as a multi-package project (S8-02, P-41): every Kotlin package is a Go package (`<case module>/<package path>`); the package of the file with `fun main` is the program. Expected `.go` files sit next to the sources by file name.
 * - A case with `<name>.header` (P-198b) also writes the library header of the sources it lists (one file name per line, `#` comments): the header of `Lib.kt` is compared with
 *   `Lib.kt.header` next to it (not a `.kt` file, so that neither the case nor its IDE module compiles it), and the case's other sources must analyse with the header in
 *   place of the listed ones (the frontend of a program that uses the library, FailKind.HEADER). The Go of the case is the same as without the marker.
 *   With `<name>.packages` too (P-198c), the other sources are then compiled against the headers into `_header_program/`: each Go file must equal the case's own (or the
 *   documented difference `<File>.go.header`, whose program must vet and print `.out` too), no Go is written for the headers, and the program's demand on the library is
 *   `<name>.demand` ([headerProgramStage]).
 * - A case with `<name>.library` (P-198d) is a library compiled alone in library mode (`Driver.compileLibrary`, ADR-0045 B'): the file is its demand, one `<kind> <key>` per line
 *   (`keyStructs lib.Point`, `erasedInterfaces lib.Box`, `inlineReferences lib.Twice`, `defaultHelpers lib.Greet.greeting`; `#` comments; empty: no demand). The header of every source
 *   is compared with `<source>.header` as in a `.header` case; the Go module of the case is [gokotlin.driver.Driver.LIBRARY_IMPORT_PREFIX], so the placeholder import paths resolve; gofmt, vet
 *   and the `.go` comparison as usual; nothing runs (a library has no `main`).
 * - [updateGolden]: rewrite (or create) the expected `.go` files instead of failing on a golden diff; nothing else is written.
 * - [afterCompile]: test hook that may alter the generated files (used to prove the gofmt and vet FAIL kinds).
 * - [bindings]: the Go bindings (S5-07) of the cases that `import go.<package>`, the native `gokt`'s ([NativeBind], P-260); null for a runner whose cases call no Go.
 * - A case with `<name>.prod` (P-401, ADR-0057) is compiled as a `gokt build --prod` compile, with the closed world of its files: its expected `.go` files pin the Go of a prod
 *   build (a call on a one-implementation type is a direct call). The marker may hold `#` comments.
 * - [prod] (P-401, `./gradlew goldenProdTest`): every case is compiled with the closed world and must behave as in dev: the same diagnostics (`.err`, `.warn`), gofmt, vet
 *   (`.vet`), and the same run (`.out`, `.panic`, `.test`). The expected `.go` files are compared only for `.prod` cases (the others pin the dev Go); a `.library` or `.export`
 *   case is skipped (library mode and export builds are never prod, ADR-0057 rules 3 and 4), and so are the stages that pin dev-only facts (the header program stage of
 *   P-198c, `.escape`, Delve).
 */
class GoldenRunner(
    private val goldenRoot: Path,
    private val workRoot: Path,
    private val rtDir: Path,
    private val updateGolden: Boolean = false,
    private val afterCompile: (Case, List<Path>) -> Unit = { _, _ -> },
    private val parallelism: Int = minOf(4, Runtime.getRuntime().availableProcessors()),
    private val bindings: NativeBind? = null,
    private val prod: Boolean = false,
) {
    /** P-401: the direct calls of the closed world over the cases of this run (a `.prod` case in dev, every case in [prod] mode), for the summary. */
    val directCalls = java.util.concurrent.atomic.AtomicInteger()

    /** The frontend bridge is one-at-a-time (Q27); everything after compilation runs in parallel. */
    private val compileLock = Any()

    /** Results in case-name order regardless of completion order. */
    fun runAll(only: String? = null, shard: GoldenShards.Shard? = null): List<CaseResult> {
        val cases = Case.discover(goldenRoot).filterIndexed { i, c -> (only == null || c.name == only) && (shard == null || shard.has(i)) }
        val pool = Executors.newFixedThreadPool(parallelism.coerceAtLeast(1))
        try {
            return cases.map { c -> pool.submit(Callable { runCase(c) }) }.map { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    fun runCase(c: Case): CaseResult {
        try {
            return flow(c)
        } catch (e: Exception) {
            return fail(c, FailKind.COMPILE, "compile", "runner error: $e")
        }
    }

    private fun flow(c: Case): CaseResult {
        c.text("skip")?.let { return CaseResult(c.name, Status.SKIP, null, "skip", it.trim()) }
        // P-401: library mode and export builds are never prod (ADR-0057 rules 3, 4)
        if (prod && c.file("library") != null) return CaseResult(c.name, Status.SKIP, null, NOT_PROD, "a library-mode case (.library) is never compiled with a closed world (ADR-0057 rule 4)")
        if (prod && c.file("export") != null) return CaseResult(c.name, Status.SKIP, null, NOT_PROD, "an export case (.export) is never a prod build (ADR-0057 rule 3)")
        val closedWorld = prod || c.file("prod") != null

        val out = workRoot.resolve(c.name)
        out.toFile().deleteRecursively()
        Files.createDirectories(out)

        // compile -> out/<case>/*.go
        val stubs = bindings?.stubsFor(c.name, c.sources).orEmpty()
        val headerSources = c.text("header")?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }?.map { c.dir.resolve(it) }
        val demand = c.text("library")?.let { text -> libraryDemand(text) ?: return fail(c, FailKind.COMPILE, "compile", "${c.name}.library: a line is no `<kind> <key>` with kind keyStructs, erasedInterfaces, inlineReferences or defaultHelpers") }
        val header = if (demand != null) gokotlin.driver.HeaderRequest(c.sources, c.dir, out.resolve(HEADER_DIR)) else headerSources?.let { gokotlin.driver.HeaderRequest(it, c.dir, out.resolve(HEADER_DIR)) }
        val compiled = synchronized(compileLock) {
            if (demand != null) Driver.compileLibrary(c.sources, out, c.dir, demand, header!!.outDir, stubs = stubs, resources = c.dir.resolve("resources"))
            else Driver.compile(c.sources, out, c.dir, stubs = stubs, packages = packageTargets(c, out), exportCheck = c.file("export") != null, resources = c.dir.resolve("resources"), lineBase = c.dir, header = header, closedWorld = closedWorld)
        }
        compiled.closedWorld?.let { directCalls.addAndGet(it.direct) }
        val errExpected = c.text("err")
        if (compiled.exitCode == 1) {
            val expected = errExpected ?: return fail(c, FailKind.COMPILE, "compile", compiled.diagnostics.joinToString("\n"))
            val got = normalize(compiled.diagnostics.joinToString("\n"))
            return if (got == normalize(expected)) CaseResult(c.name, Status.PASS, null, "diag")
            else fail(c, FailKind.DIAG_DIFF, "diag", diff(normalize(expected), got))
        }
        if (compiled.exitCode != 0) return fail(c, FailKind.COMPILE, "compile", compiled.internalError ?: "internal error (exit ${compiled.exitCode})")
        if (errExpected != null) return fail(c, FailKind.DIAG_DIFF, "diag", "expected diagnostics, but the case compiled:\n${normalize(errExpected)}")
        // `<case>.warn` (P-293): the warnings of a case that compiles, all of them in report order; without the file they are not compared
        c.text("warn")?.let { warnExpected ->
            val got = normalize(compiled.diagnostics.joinToString("\n"))
            if (got != normalize(warnExpected)) return fail(c, FailKind.DIAG_DIFF, "diag", diff(normalize(warnExpected), got) + "\nall warnings:\n$got")
        }

        // P-401: the header program stage compares the program against the header with the compile of all sources, where the library's types are the program's; a prod
        // compile closes over the latter only (ADR-0057 rule 6), so in prod mode the stage would compare two different closed worlds
        if (header != null && !prod) headerStage(c, out, header, compiled.headerFiles, stubs, compiled.files, program = demand == null)?.let { return it }

        val goFiles = compiled.files
        afterCompile(c, goFiles)
        LineDirectives.problem(goFiles, c.sources)?.let { return fail(c, FailKind.LINE, "line", it) }
        writeGoMod(out, goFiles, if (demand != null) Driver.LIBRARY_IMPORT_PREFIX else "goldencase")

        // gofmt -l
        val fmt = GoTool.gofmtList(out, goFiles)
        if (fmt.exit != 0 || fmt.stdout.isNotBlank()) return fail(c, FailKind.GOFMT, "gofmt", "gofmt -l lists:\n${fmt.stdout}${fmt.stderr}")

        // go vet
        val vet = GoTool.vet(out, all = c.file("packages") != null || demand != null)
        // `<case>.vet` (P-293): the findings that go vet must report (one substring per line), for a case whose Go is wrong on purpose (a warning of the compiler says so)
        val vetSpec = c.text("vet")
        if (vetSpec != null) {
            if (vet.exit == 0) return fail(c, FailKind.VET, "vet", "expected go vet findings (.vet exists), but go vet passed")
            val missing = vetSpec.lines().map { it.trim() }.filter { it.isNotEmpty() }.filter { it !in vet.stderr + vet.stdout }
            if (missing.isNotEmpty()) return fail(c, FailKind.VET, "vet", "go vet lacks ${missing.joinToString()}:\n${vet.stderr}${vet.stdout}")
        } else if (vet.exit != 0) return fail(c, FailKind.VET, "vet", vet.stderr + vet.stdout)

        // expected .go files (P-401: in prod mode those of a `.prod` case only, the others pin the Go of a dev build)
        if (!prod || c.file("prod") != null) for (f in goFiles) {
            val expected = c.dir.resolve(f.fileName.toString())
            val actual = Files.readString(f)
            if (Files.isRegularFile(expected)) {
                val want = Files.readString(expected)
                if (want == actual) continue
                if (updateGolden) Files.writeString(expected, actual)
                else return fail(c, FailKind.GOLDEN_DIFF, "golden", "${expected.fileName}:\n" + diff(want, actual))
            } else if (updateGolden) {
                Files.writeString(expected, actual)
            }
        }

        // P-198d: a library has no program to run
        if (demand != null) return CaseResult(c.name, Status.PASS, null, "golden")

        // `<case>.escape` (P-331): what Go's escape analysis (`go build -gcflags=-m`) must say about the case's package, one substring per line (`p does not escape`,
        // `inlining call to rt.NotNilSlice`); a line `!text` is a substring it must not print (`!&rt.Pair`). For Go that must allocate nothing where Kotlin made nothing.
        c.text("escape")?.takeIf { !prod }?.let { spec ->
            val m = GoTool.escapes(out)
            if (m.exit != 0) return fail(c, FailKind.ESCAPE, "escape", "go build -gcflags=-m failed:\n${m.stderr}${m.stdout}")
            val report = m.stderr + m.stdout
            val wrong = spec.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.filter { line ->
                if (line.startsWith("!")) line.substring(1) in report else line !in report
            }
            if (wrong.isNotEmpty()) return fail(c, FailKind.ESCAPE, "escape", "escape analysis does not match ${wrong.joinToString { "`$it`" }}:\n$report")
        }

        // `<case>.test`: the `_test.go` files of the case are run with `go test -v` (P-45); the normalised output is `.out`
        c.text("test")?.let { return testStage(c, out, it.trim() == "fail") }

        // go run
        val run = GoTool.run(out, race = c.file("race") != null)
        val panicSpec = c.text("panic")
        if (run.timedOut) return fail(c, FailKind.RUNTIME, "run", "go run timed out\n${run.stderr}")
        if (panicSpec != null) {
            if (run.exit == 0) return fail(c, FailKind.TRACE, "run", "expected a panic (.panic exists) but the program exited 0")
            val missing = panicSpec.lines().map { it.trim() }.filter { it.isNotEmpty() }.filter { it !in run.stderr }
            if (missing.isNotEmpty()) return fail(c, FailKind.TRACE, "run", "stderr lacks ${missing.joinToString()}:\n${run.stderr}")
        } else if (run.exit != 0) {
            return fail(c, FailKind.RUNTIME, "run", "exit ${run.exit}\n${run.stderr}")
        }

        // stdout == .out
        val want = c.text("out")
        val passed = if (want == null) {
            if (panicSpec != null) CaseResult(c.name, Status.PASS, null, "run")
            else return fail(c, FailKind.STDOUT_DIFF, "stdout", "case has no .out file")
        } else if (run.stdout == want) CaseResult(c.name, Status.PASS, null, "stdout")
        else return fail(c, FailKind.STDOUT_DIFF, "stdout", diff(want, run.stdout))

        return (if (prod) null else delve(c, out)) ?: passed
    }

    /**
     * Test stage (P-45, spec 07): `go test -count=1 -v` (with `-race` for a case with a `<name>.race` marker). `<name>.test` holding `fail` says that the run must fail
     * (exit 1, a failing assertion: its output has the `.kt:<line>` of the assertion, which proves that the `//line` directives reach `go test`); otherwise it must pass.
     * The output, with the durations taken out, is compared with `<name>.out`.
     */
    private fun testStage(c: Case, out: Path, expectFail: Boolean): CaseResult {
        val run = GoTool.test(out, race = c.file("race") != null)
        if (run.timedOut) return fail(c, FailKind.RUNTIME, "test", "go test timed out\n${run.stdout}${run.stderr}")
        if (expectFail && run.exit != 1) return fail(c, FailKind.TRACE, "test", "expected go test to fail (exit 1), exit ${run.exit}:\n${run.stdout}${run.stderr}")
        if (!expectFail && run.exit != 0) return fail(c, FailKind.RUNTIME, "test", "go test exit ${run.exit}\n${run.stdout}${run.stderr}")
        val got = normalizeTestOutput(run.stdout)
        // the expected output of a test case is the one thing -PupdateGolden writes besides the `.go` files
        if (updateGolden) Files.writeString(c.dir.resolve("${c.name}.out"), got)
        val want = c.text("out") ?: return fail(c, FailKind.STDOUT_DIFF, "stdout", "case has no .out file; go test printed:\n$got")
        return if (got == want) CaseResult(c.name, Status.PASS, null, "test") else fail(c, FailKind.STDOUT_DIFF, "stdout", diff(want, got))
    }

    /** `--- PASS: TestX (0.00s)` -> `--- PASS: TestX`, `ok  \tpkg\t0.012s` -> `ok  \tpkg`: what varies between runs is cut. */
    private fun normalizeTestOutput(s: String): String =
        s.lines().joinToString("\n") { it.replace(Regex(" \\(\\d+\\.\\d+s\\)$"), "").replace(Regex("\\t\\d+\\.\\d+s$"), "") }

    /**
     * Header stage (P-198b): every header file equals `<source>.header` (`Lib.kt.header`) (rewritten with [updateGolden]), every listed source has one, and the other sources of the case analyse
     * without an error with the header in place of the listed sources (as a program's frontend would see the library). Null when all of that holds.
     */
    private fun headerStage(c: Case, out: Path, header: gokotlin.driver.HeaderRequest, files: List<Path>, stubs: List<Path>, compiledA: List<Path>, program: Boolean = true): CaseResult? {
        val written = files.associateBy { header.outDir.relativize(it).toString() }
        for (src in header.sources) {
            val rel = c.dir.relativize(src).toString()
            val actual = written[rel]?.let { Files.readString(it) } ?: return fail(c, FailKind.HEADER, "header", "no header was written for $rel")
            val expected = c.dir.resolve("$rel.header") // Lib.kt -> Lib.kt.header
            if (Files.isRegularFile(expected)) {
                val want = Files.readString(expected)
                if (want == actual) continue
                if (updateGolden) Files.writeString(expected, actual)
                else return fail(c, FailKind.GOLDEN_DIFF, "header", "${expected.fileName}:\n" + diff(want, actual))
            } else if (updateGolden) Files.writeString(expected, actual)
            else return fail(c, FailKind.HEADER, "header", "${expected.fileName} is missing (-PupdateGolden writes it)")
        }
        // a library-mode case (P-198d) has no program: its header is compared only
        if (!program) return null
        val programSources = c.sources.filter { it !in header.sources }
        // P-198f: headers of `@file:GoBuild` sources that exclude each other cannot be analysed at once; the program stage compiles the program against them selection by selection
        if (c.file("packages") != null && Driver.constrainedFiles(files).isNotEmpty()) return headerProgramStage(c, out, programSources, files, stubs, compiledA)
        val fe = synchronized(compileLock) { gokotlin.frontend.FrontendBridge.analyze(programSources, gokotlin.frontend.FrontendOptions(root = c.dir, stubSources = stubs + files)) }
        val errors = fe.diagnostics.filter { it.severity == gokotlin.frontend.Severity.ERROR }
        if (fe !is gokotlin.frontend.FrontendResult.Success || errors.isNotEmpty()) {
            return fail(c, FailKind.HEADER, "header", "the program does not analyse with the library header in place of the library:\n" + errors.joinToString("\n") { it.render() })
        }
        return if (c.file("packages") != null) headerProgramStage(c, out, programSources, files, stubs, compiledA) else null
    }

    /**
     * Header program stage (P-198c): the program (the sources the `.header` file does not list) compiled against the headers in place of the library sources gives, file by file,
     * the same Go as the compile of program and library together ([compiledA], ADR-0045 A), and generates no Go for the library. A documented difference (ADR-0045, "Amended in
     * P-198c") is the expected `<File>.go.header` of the case, the Go of that file against the header; then the program against the header, with the library's Go of [compiledA],
     * must pass gofmt, go vet and print `.out` too. `<name>.demand` is the program's demand on the library ([gokotlin.backend.LibraryDemand], one line per helper).
     * [updateGolden] rewrites `.go.header` (deletes it when the difference is gone) and `.demand`. Null when all of that holds.
     */
    private fun headerProgramStage(c: Case, out: Path, program: List<Path>, headers: List<Path>, stubs: List<Path>, compiledA: List<Path>): CaseResult? {
        val hOut = out.resolve(HEADER_PROGRAM_DIR)
        val r = synchronized(compileLock) {
            Driver.compile(program, hOut, c.dir, stubs = stubs, packages = packageTargets(c, hOut), exportCheck = c.file("export") != null, resources = c.dir.resolve("resources"), lineBase = c.dir,
                libraryHeaders = headers.associateWith { "library" })
        }
        if (!r.ok) return fail(c, FailKind.HEADER, "header", "the program does not compile against the library header:\n" + (r.diagnostics + listOfNotNull(r.internalError)).joinToString("\n"))
        val programA = compiledA.associateBy { out.relativize(it).toString() }
        val written = r.files.associateBy { hOut.relativize(it).toString() }
        val programFiles = program.map { Driver.goFileName(it.toString()) }.toSet()
        for ((rel, a) in programA) if (a.fileName.toString() in programFiles && rel !in written) return fail(c, FailKind.HEADER, "header", "the compile against the header wrote no $rel")
        var differs = false
        for ((rel, f) in written) {
            val a = programA[rel] ?: return fail(c, FailKind.HEADER, "header", "the compile against the header wrote $rel, which the compile of the sources did not (a library file?)")
            val sameAsA = Files.readString(a)
            val got = Files.readString(f)
            val documented = c.dir.resolve("${f.fileName}.header")
            if (got != sameAsA) differs = true
            if (Files.isRegularFile(documented)) {
                val want = Files.readString(documented)
                when {
                    got == sameAsA -> if (updateGolden) Files.delete(documented) else return fail(c, FailKind.GOLDEN_DIFF, "header", "$rel against the header no longer differs from the compile of the sources: delete ${documented.fileName}")
                    want != got -> if (updateGolden) Files.writeString(documented, got) else return fail(c, FailKind.GOLDEN_DIFF, "header", "${documented.fileName}:\n" + diff(want, got))
                }
            } else if (got != sameAsA) {
                if (updateGolden) Files.writeString(documented, got)
                else return fail(c, FailKind.GOLDEN_DIFF, "header", "$rel against the header differs from the compile of the sources (a documented difference is a ${documented.fileName}):\n" + diff(sameAsA, got))
            }
        }
        if (differs) {
            // the program as it is against the header, with the library's Go: it must build, vet and run like the compile of the sources
            val library = compiledA.filter { out.relativize(it).toString() !in written }
            val all = written.values + library.map { a -> hOut.resolve(out.relativize(a).toString()).also { Files.createDirectories(it.parent); Files.copy(a, it, java.nio.file.StandardCopyOption.REPLACE_EXISTING) } }
            writeGoMod(hOut, all)
            val fmt = GoTool.gofmtList(hOut, written.values.toList())
            if (fmt.exit != 0 || fmt.stdout.isNotBlank()) return fail(c, FailKind.GOFMT, "header", "gofmt -l lists (against the header):\n${fmt.stdout}${fmt.stderr}")
            val vet = GoTool.vet(hOut, all = true)
            if (vet.exit != 0) return fail(c, FailKind.VET, "header", "go vet (against the header):\n" + vet.stderr + vet.stdout)
            val run = GoTool.run(hOut)
            if (run.exit != 0) return fail(c, FailKind.RUNTIME, "header", "go run (against the header): exit ${run.exit}\n${run.stderr}")
            c.text("out")?.let { want -> if (run.stdout != want) return fail(c, FailKind.STDOUT_DIFF, "header", "go run (against the header):\n" + diff(want, run.stdout)) }
        }
        val demand = r.demands.entries.flatMap { (lib, d) ->
            d.keyStructs.map { "$lib keyStruct $it" } + d.erasedInterfaces.map { "$lib erasedInterface $it" } + d.inlineReferences.map { "$lib inlineReference $it" } + d.defaultHelpers.map { "$lib defaultHelper $it" } + d.companionStarts.map { "$lib companionStart $it" }
        }.joinToString("") { it + "\n" }
        val expected = c.dir.resolve("${c.name}.demand")
        if (Files.isRegularFile(expected)) {
            if (Files.readString(expected) != demand) {
                if (updateGolden) Files.writeString(expected, demand) else return fail(c, FailKind.GOLDEN_DIFF, "header", "${expected.fileName}:\n" + diff(Files.readString(expected), demand))
            }
        } else if (demand.isNotEmpty()) {
            if (updateGolden) Files.writeString(expected, demand) else return fail(c, FailKind.GOLDEN_DIFF, "header", "the program has a demand on the library but the case has no ${expected.fileName}:\n$demand")
        }
        return null
    }

    /** Debug stage (spec 07#debug-cases-testsdebug): null when the case has no Delve script or everything matched. */
    private fun delve(c: Case, out: Path): CaseResult? {
        val scripts = c.delveScripts()
        if (scripts.isEmpty()) return null
        val dlv = GoTool.findDlv() ?: return CaseResult(c.name, Status.SKIP, null, "skip", "dlv not found (PATH or \$(go env GOPATH)/bin): debug stage not run")
        val build = GoTool.buildDebug(out, DEBUG_BINARY)
        if (build.exit != 0) return fail(c, FailKind.COMPILE, "debug", "go build -gcflags=all=\"-N -l\":\n${build.stderr}${build.stdout}")
        for (script in scripts) {
            val expectFile = script.resolveSibling(script.fileName.toString() + ".expect")
            if (!Files.isRegularFile(expectFile)) return fail(c, FailKind.DELVE, "debug", "${script.fileName} has no ${expectFile.fileName}")
            val r = GoTool.dlv(dlv, out, "./$DEBUG_BINARY", script)
            val transcript = r.stdout + r.stderr
            if (r.timedOut) return fail(c, FailKind.DELVE, "debug", "dlv timed out running ${script.fileName}\n$transcript")
            var from = 0
            for (line in Files.readAllLines(expectFile).map { it.trim() }.filter { it.isNotEmpty() }) {
                val at = transcript.indexOf(line, from)
                if (at < 0) return fail(c, FailKind.DELVE, "debug", "${script.fileName}: expected line not found (in order after offset $from): '$line'\ntranscript:\n$transcript")
                from = at + line.length
            }
        }
        return CaseResult(c.name, Status.PASS, null, "debug")
    }

    /** The Go package of every Kotlin package of a `.packages` case: the one of the file with `fun main` is `main` in [out], the others are `<out>/<path>`; null for any other case. */
    private fun packageTargets(c: Case, out: Path): ((String) -> gokotlin.driver.PackageTarget)? {
        if (c.file("packages") == null) return null
        fun pkgOf(f: Path) = Files.readAllLines(f).firstNotNullOfOrNull { Regex("""^package\s+([\w.]+)""").find(it)?.groupValues?.get(1) }.orEmpty()
        val main = c.sources.firstOrNull { f -> Files.readAllLines(f).any { it.startsWith("fun main(") } }?.let(::pkgOf)
        return { kotlin ->
            if (kotlin == main) gokotlin.driver.PackageTarget("goldencase", "main", out)
            else gokotlin.driver.PackageTarget("goldencase/" + kotlin.replace('.', '/'), kotlin.substringAfterLast('.'), out.resolve(kotlin.replace('.', '/')))
        }
    }

    private fun writeGoMod(out: Path, goFiles: List<Path>, module: String = "goldencase") {
        val usesRt = goFiles.any { Files.readString(it).contains("\"$RT_MODULE") }
        val sb = StringBuilder("module $module\n\ngo 1.26\n")
        if (usesRt) sb.append("\nrequire $RT_MODULE v0.0.0\n\nreplace $RT_MODULE => ${rtDir.toAbsolutePath().normalize()}\n")
        Files.writeString(out.resolve("go.mod"), sb.toString())
    }

    private fun fail(c: Case, kind: FailKind, stage: String, detail: String) = CaseResult(c.name, Status.FAIL, kind, stage, detail)

    /** The demand of a `.library` case (P-198d): `<kind> <key>` per line, `#` comments; null when a line is malformed. */
    private fun libraryDemand(text: String): gokotlin.backend.LibraryDemand? {
        val d = gokotlin.backend.LibraryDemand()
        for (line in text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }) {
            val parts = line.split(Regex("\\s+"))
            if (parts.size != 2) return null
            val set = when (parts[0]) { "keyStructs" -> d.keyStructs; "erasedInterfaces" -> d.erasedInterfaces; "inlineReferences" -> d.inlineReferences; "defaultHelpers" -> d.defaultHelpers; "companionStarts" -> d.companionStarts; else -> return null }
            set += parts[1]
        }
        return d
    }

    private fun normalize(s: String): String = s.lines().joinToString("\n") { it.trimEnd() }.trim()

    private fun diff(expected: String, actual: String): String {
        val e = expected.lines()
        val a = actual.lines()
        val i = (0 until minOf(e.size, a.size)).firstOrNull { e[it] != a[it] } ?: minOf(e.size, a.size)
        return "first difference at line ${i + 1}:\n  expected: ${e.getOrNull(i) ?: "<end>"}\n  actual:   ${a.getOrNull(i) ?: "<end>"}"
    }

    companion object {
        const val DEBUG_BINARY = "case.bin"
        /** P-401: the stage of a case that `--prod` does not apply to (a library-mode or export case): a SKIP by design, which [StrictSkip] leaves a SKIP. */
        const val NOT_PROD = "not-prod"
        /** P-198b: where a `.header` case's header is written, inside the case's work directory. */
        const val HEADER_DIR = "_header"
        /** P-198c: where a `.header` case's program is compiled against the header (a `_` directory: `go vet ./...` and `go run` leave it out). */
        const val HEADER_PROGRAM_DIR = "_header_program"
        const val RT_MODULE = "github.com/CaspianVahagn/gokotlin/rt"

        /** Summary table: case, stage, status; details of every FAIL below it. */
        fun summary(results: List<CaseResult>, directCalls: Int? = null): String {
            val w = maxOf(4, results.maxOfOrNull { it.name.length } ?: 0)
            val sb = StringBuilder()
            sb.appendLine("%-${w}s  %-8s  %s".format("case", "stage", "result"))
            for (r in results) {
                val res = if (r.status == Status.FAIL) "FAIL (${r.kind!!.label})" else r.status.name
                sb.appendLine("%-${w}s  %-8s  %s".format(r.name, r.stage, res))
            }
            val n = { s: Status -> results.count { it.status == s } }
            sb.appendLine("${n(Status.PASS)} passed, ${n(Status.FAIL)} failed, ${n(Status.SKIP)} skipped")
            if (directCalls != null) sb.appendLine("closed world (--prod): $directCalls direct calls")
            for (r in results) {
                if (r.status == Status.FAIL || r.status == Status.SKIP && r.detail.isNotEmpty()) {
                    sb.appendLine().appendLine("${r.status} ${r.name}: ${r.detail.prependIndent("  ").trimStart()}")
                }
            }
            return sb.toString()
        }
    }
}

/**
 * CLI entry: `--golden <dir> [--golden <dir2>…] --work <dir> --rt <dir> [--case <name>] [--update-golden] [--prod] [--jobs <n>]`. Exit 1 on any FAIL, 2 on usage errors. `--prod` (P-401,
 * `goldenProdTest`): every case compiled with the closed world of `gokt build --prod` and compared with the dev expectations ([GoldenRunner] `prod`).
 */
fun main(args: Array<String>) {
    fun opt(name: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    val cwd = Path.of("").toAbsolutePath()
    val goldens = args.indices.filter { args[it] == "--golden" }.mapNotNull { args.getOrNull(it + 1) }.ifEmpty { listOf("tests/golden") }
        .map { Path.of(it).toAbsolutePath() }
    val workBase = Path.of(opt("--work") ?: "build/golden").toAbsolutePath()
    val rt = Path.of(opt("--rt") ?: "rt").toAbsolutePath()
    val only = opt("--case")?.takeIf { it.isNotBlank() }
    val update = "--update-golden" in args
    val prod = "--prod" in args
    if (prod && update) {
        System.err.println("--prod with --update-golden: the expected .go of a case is that of a dev build (a .prod case is compiled prod in goldenTest too); update with goldenTest")
        kotlin.system.exitProcess(2)
    }
    // P-260: the native gokt of this checkout binds the cases' Go packages (the Gradle task goldenTest builds it: nativeGokt)
    if (System.getenv("GOKT_NATIVE").isNullOrBlank()) {
        System.err.println("GOKT_NATIVE is not set: the golden cases are bound by the native gokt of this checkout (./gradlew goldenTest builds it, task nativeGokt)")
        kotlin.system.exitProcess(2)
    }
    if (only != null && goldens.none { g -> Case.discover(g).any { it.name == only } }) {
        System.err.println("no case '$only' in ${goldens.joinToString()} (cwd $cwd)")
        kotlin.system.exitProcess(2)
    }
    val shard = opt("--shard")?.let { GoldenShards.Shard.parse(it) ?: run { System.err.println("--shard $it: <index>/<count> expected"); kotlin.system.exitProcess(2) } }
    if (shard != null) GoldenShards.endWithParent()
    // several roots (golden + debug): one work directory per root, results concatenated in root order
    fun work(i: Int) = if (goldens.size == 1) workBase else workBase.resolve(goldens[i].fileName.toString())
    fun runHere(): GoldenShards.Results {
        var direct = 0
        val all = goldens.flatMapIndexed { i, g ->
            // the cases that call Go are bound one at a time per process, each process in a scratch module of its own
            val bindings = NativeBind.fromEnvironment(Path.of("bind").toAbsolutePath(), work(i).resolve(if (shard == null) "_bindings" else "_bindings-${shard.index}"))
            if (only != null && Case.discover(g).none { it.name == only }) emptyList()
            else GoldenRunner(g, work(i), rt, update, bindings = bindings, prod = prod).let { r -> r.runAll(only, shard).map { i to it }.also { direct += r.directCalls.get() } }
        }
        return GoldenShards.Results(all, direct)
    }
    if (shard != null) {
        GoldenShards.write(Path.of(opt("--results") ?: "results-${shard.index}"), runHere())
        kotlin.system.exitProcess(0)
    }
    // P-690: a full run is split over processes, `--jobs <n>` (1: all in this process)
    val jobs = opt("--jobs")?.takeIf { it.isNotBlank() }?.let { it.toIntOrNull()?.takeIf { n -> n > 0 } ?: run { System.err.println("--jobs $it: a number from 1 expected"); kotlin.system.exitProcess(2) } }
        ?: GoldenShards.defaultJobs()
    val run = if (only != null || jobs == 1) runHere() else {
        println("golden cases in $jobs processes")
        GoldenShards(jobs, args.toList(), workBase.resolve("_shards")).run(goldens.flatMapIndexed { i, g -> Case.discover(g).map { i to it.name } })
    }
    val all = run.cases.map { it.second }
    val direct = run.directCalls
    // P-401: a case that --prod does not apply to stays a SKIP under strict SKIP (it is no missing tool)
    val strict = StrictSkip.enabled()
    val results = all.map { r -> if (r.stage == GoldenRunner.NOT_PROD) r else StrictSkip.apply(listOf(r), strict).single() }
    print(GoldenRunner.summary(results, if (prod) direct else null))
    kotlin.system.exitProcess(if (results.any { it.status == Status.FAIL }) 1 else 0)
}
