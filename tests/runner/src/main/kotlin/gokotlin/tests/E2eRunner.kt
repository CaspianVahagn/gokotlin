package gokotlin.tests

import gokotlin.cli.Gokt
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name

/**
 * Runs the projects below `tests/e2e/<name>/` (spec 07#constraints, S5-10): each is a Go module with Kotlin sources. `gokt build` (the S8-01 API, in
 * process) generates `gen/`, then
 * - a project with Kotlin tests (`src/test/kotlin`, P-45): built with the tests (`gokt test`), then `go test -race -v ./...`; with an `expected.fail` file the run must fail and its output must
 *   contain every line of that file (a failing assertion names the `.kt` line, which is how the `//line` directives are proven to reach `go test`),
 * - a project with `*_test.go` files at its root: `go test -race ./...`,
 * - else the program (`gen/cmd/<name>`) runs and its stdout is compared with `expected.out`.
 *
 * A project whose third-party modules are not in the Go module cache is SKIPped with the reason (the runs are offline: GOPROXY=off in the Gradle task).
 */
class E2eRunner(private val e2eRoot: Path, private val bindDir: Path) {
    fun runAll(only: String? = null): List<CaseResult> {
        val dirs = Files.list(e2eRoot).use { s -> s.filter { Files.isRegularFile(it.resolve("go.mod")) }.sorted().toList() }
        return dirs.filter { only == null || it.name == only }.map { runProject(it) }
    }

    fun runProject(dir: Path): CaseResult {
        val name = dir.name
        missingModule(dir)?.let { return CaseResult(name, Status.SKIP, null, "skip", it) }
        val log = ByteArrayOutputStream()
        val err = PrintStream(log, true)
        val kotlinTests = Files.isDirectory(dir.resolve("src/test/kotlin"))
        val outcome = try { Gokt.build(dir, err, bindDir, tests = kotlinTests) } catch (e: Exception) { return CaseResult(name, Status.FAIL, FailKind.COMPILE, "build", "gokt build: $e") }
        if (outcome.exitCode != 0) return CaseResult(name, Status.FAIL, FailKind.COMPILE, "build", log.toString().trim())
        val layout = outcome.layout!!

        val gofmt = GoTool.exec(dir, "gofmt", "-l", "gen")
        if (gofmt.exit != 0 || gofmt.stdout.isNotBlank()) return CaseResult(name, Status.FAIL, FailKind.GOFMT, "gofmt", "gofmt -l gen lists:\n${gofmt.stdout}${gofmt.stderr}")

        if (kotlinTests) {
            val t = GoTool.exec(dir, "go", "test", "-race", "-count=1", "-v", "./...")
            val output = t.stdout + t.stderr
            val expectedFail = dir.resolve("expected.fail")
            if (!Files.isRegularFile(expectedFail)) return if (t.exit == 0) CaseResult(name, Status.PASS, null, "go test") else CaseResult(name, Status.FAIL, FailKind.RUNTIME, "go test", output)
            if (t.exit != 1) return CaseResult(name, Status.FAIL, FailKind.TRACE, "go test", "expected go test to fail (expected.fail exists), exit ${t.exit}:\n$output")
            val missing = Files.readAllLines(expectedFail).map { it.trim() }.filter { it.isNotEmpty() }.filter { it !in output }
            return if (missing.isEmpty()) CaseResult(name, Status.PASS, null, "go test (expected failure)") else CaseResult(name, Status.FAIL, FailKind.TRACE, "go test", "output lacks ${missing.joinToString()}:\n$output")
        }

        val hasGoTests = Files.list(dir).use { s -> s.anyMatch { it.fileName.toString().endsWith("_test.go") } }
        if (hasGoTests) {
            val t = GoTool.exec(dir, "go", "test", "-race", "-count=1", "./...")
            return if (t.exit == 0) CaseResult(name, Status.PASS, null, "go test") else CaseResult(name, Status.FAIL, FailKind.RUNTIME, "go test", t.stdout + t.stderr)
        }
        val expected = dir.resolve("expected.out")
        if (!Files.isRegularFile(expected)) return CaseResult(name, Status.FAIL, FailKind.STDOUT_DIFF, "stdout", "project has neither *_test.go nor expected.out")
        val out = ByteArrayOutputStream()
        val code = Gokt.run(layout, emptyList(), err, out)
        if (code != 0) return CaseResult(name, Status.FAIL, FailKind.RUNTIME, "run", "exit $code\n${log}")
        val want = Files.readString(expected)
        val got = out.toString(Charsets.UTF_8)
        if (got == want) return CaseResult(name, Status.PASS, null, "stdout")
        val w = want.lines(); val g = got.lines()
        val i = (0 until minOf(w.size, g.size)).firstOrNull { w[it] != g[it] } ?: minOf(w.size, g.size)
        return CaseResult(name, Status.FAIL, FailKind.STDOUT_DIFF, "stdout", "first difference at line ${i + 1}:\n  expected: ${w.getOrNull(i) ?: "<end>"}\n  actual:   ${g.getOrNull(i) ?: "<end>"}")
    }

    /** The reason to skip: a module of go.mod (other than the local rt) that is not in the module cache. */
    private fun missingModule(dir: Path): String? {
        val cache = GoTool.exec(dir, "go", "env", "GOMODCACHE").stdout.trim()
        for (line in Files.readAllLines(dir.resolve("go.mod")).map { it.trim().removePrefix("require").trim() }) {
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 2 || !parts[1].startsWith("v") || parts[0] == GoldenRunner.RT_MODULE) continue
            val escaped = parts[0].map { if (it.isUpperCase()) "!" + it.lowercaseChar() else it.toString() }.joinToString("")
            if (!Files.isDirectory(Path.of(cache, "$escaped@${parts[1]}"))) {
                return "${parts[0]}@${parts[1]} is not in the Go module cache ($cache) and the e2e runs are offline: run `go mod download ${parts[0]}` once"
            }
        }
        return null
    }
}

/** CLI entry: `--e2e <dir> --bind <dir> [--case <name>]`. Exit 1 on any FAIL. */
fun main(args: Array<String>) {
    fun opt(name: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    val root = Path.of(opt("--e2e") ?: "tests/e2e").toAbsolutePath()
    val bind = Path.of(opt("--bind") ?: "bind").toAbsolutePath()
    val only = opt("--case")?.takeIf { it.isNotBlank() }
    val results = E2eRunner(root, bind).runAll(only)
    if (only != null && results.isEmpty()) { System.err.println("no e2e project '$only' in $root"); kotlin.system.exitProcess(2) }
    print(GoldenRunner.summary(results))
    kotlin.system.exitProcess(if (results.any { it.status == Status.FAIL }) 1 else 0)
}
