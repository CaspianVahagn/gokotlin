package gokotlin.tests

import gokotlin.cli.Cli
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
 * A project with `expected.warn` is built without the cache, and the warnings of the build (`<file>.kt:<line>:<col>: warning: ...`) must be the lines of that file (P-452).
 *
 * A project whose third-party modules are not in the Go module cache is SKIPped with the reason (the runs are offline: GOPROXY=off in the Gradle task).
 */
class E2eRunner(private val e2eRoot: Path, private val bindDir: Path, private val exportCheck: Boolean = false, private val determinism: Boolean = false) {
    fun runAll(only: String? = null): List<CaseResult> {
        val dirs = Files.list(e2eRoot).use { s -> s.filter { Files.isRegularFile(it.resolve("go.mod")) }.sorted().toList() }
        return dirs.filter { only == null || it.name == only }.map { runProject(it) }
    }

    fun runProject(dir: Path): CaseResult {
        val name = dir.name
        missingModule(dir)?.let { return CaseResult(name, Status.SKIP, null, "skip", it) }
        if (!Files.isDirectory(dir.resolve("src"))) return pureGo(dir)
        val log = ByteArrayOutputStream()
        val err = PrintStream(log, true)
        val fixtures = Files.isDirectory(dir.resolve("src/testFixtures/kotlin"))
        val kotlinTests = Files.isDirectory(dir.resolve("src/test/kotlin")) || fixtures
        val built = try { build(dir, err, kotlinTests, noCache = Files.isRegularFile(dir.resolve("expected.warn"))) } catch (e: Exception) { return CaseResult(name, Status.FAIL, FailKind.COMPILE, "build", "gokt build: $e") }
        if (built != 0) return CaseResult(name, Status.FAIL, FailKind.COMPILE, "build", log.toString().trim())

        warnings(dir, log.toString())?.let { return CaseResult(name, Status.FAIL, FailKind.GOLDEN_DIFF, "warnings", it) }

        val gofmt = GoTool.exec(dir, "gofmt", "-l", "gen")
        if (gofmt.exit != 0 || gofmt.stdout.isNotBlank()) return CaseResult(name, Status.FAIL, FailKind.GOFMT, "gofmt", "gofmt -l gen lists:\n${gofmt.stdout}${gofmt.stderr}")

        if (determinism) deterministic(dir, kotlinTests, err, log)?.let { return CaseResult(name, Status.FAIL, FailKind.GOLDEN_DIFF, "determinism", it) }

        if (Files.isRegularFile(dir.resolve("prod.check"))) prodStep(dir)?.let { return CaseResult(name, Status.FAIL, FailKind.RUNTIME, "prod", it) }

        apiCheck(dir)?.let { return CaseResult(name, Status.FAIL, FailKind.GOLDEN_DIFF, "api", it) }
        val exportTree = Files.isRegularFile(dir.resolve("export.out"))
        if (exportTree) exportStep(dir)?.let { return CaseResult(name, Status.FAIL, FailKind.GOLDEN_DIFF, "export", it) }

        if (kotlinTests) {
            val t = GoTool.exec(dir, "go", "test", "-race", "-count=1", "-v", "./...")
            val output = t.stdout + t.stderr
            val expectedFail = dir.resolve("expected.fail")
            if (!Files.isRegularFile(expectedFail)) {
                if (t.exit != 0) return CaseResult(name, Status.FAIL, FailKind.RUNTIME, "go test", output)
                if (fixtures) productionHasNoFixtures(dir, err, log)?.let { return CaseResult(name, Status.FAIL, FailKind.RUNTIME, "fixtures", it) }
                return CaseResult(name, Status.PASS, null, "go test")
            }
            if (t.exit != 1) return CaseResult(name, Status.FAIL, FailKind.TRACE, "go test", "expected go test to fail (expected.fail exists), exit ${t.exit}:\n$output")
            val missing = Files.readAllLines(expectedFail).map { it.trim() }.filter { it.isNotEmpty() }.filter { it !in output }
            return if (missing.isEmpty()) CaseResult(name, Status.PASS, null, "go test (expected failure)") else CaseResult(name, Status.FAIL, FailKind.TRACE, "go test", "output lacks ${missing.joinToString()}:\n$output")
        }

        val hasGoTests = Files.list(dir).use { s -> s.anyMatch { it.fileName.toString().endsWith("_test.go") } }
        if (exportTree && !hasGoTests) return CaseResult(name, Status.PASS, null, "export")
        if (hasGoTests) {
            val t = GoTool.exec(dir, "go", "test", "-race", "-count=1", "./...")
            return if (t.exit == 0) CaseResult(name, Status.PASS, null, "go test") else CaseResult(name, Status.FAIL, FailKind.RUNTIME, "go test", t.stdout + t.stderr)
        }
        val expected = dir.resolve("expected.out")
        if (!Files.isRegularFile(expected)) return CaseResult(name, Status.FAIL, FailKind.STDOUT_DIFF, "stdout", "project has neither *_test.go nor expected.out")
        val out = ByteArrayOutputStream()
        // P-252c: `gokt run` (the native gokt) runs the program of the build above; nothing changed, so it compiles nothing
        val code = Cli.execute(listOf("run"), dir, PrintStream(out, true), err, programOut = out, env = bindEnv())
        if (code != 0) return CaseResult(name, Status.FAIL, FailKind.RUNTIME, "run", "exit $code\n${log}")
        val want = Files.readString(expected)
        val got = out.toString(Charsets.UTF_8)
        if (got == want) return CaseResult(name, Status.PASS, null, "stdout")
        val w = want.lines(); val g = got.lines()
        val i = (0 until minOf(w.size, g.size)).firstOrNull { w[it] != g[it] } ?: minOf(w.size, g.size)
        return CaseResult(name, Status.FAIL, FailKind.STDOUT_DIFF, "stdout", "first difference at line ${i + 1}:\n  expected: ${w.getOrNull(i) ?: "<end>"}\n  actual:   ${g.getOrNull(i) ?: "<end>"}")
    }

    /**
     * P-44: a project without Kotlin sources is a pure Go module (the consumer of an exported library, tests/interop/consumer). It is built and tested exactly as a Go developer without
     * a JDK would: `JAVA_HOME` unset and no `java` on `PATH` ([JdkFree]); the step fails when a JDK tool is still reachable, so that it cannot pass by accident on a machine where it finds one.
     */
    private fun pureGo(dir: Path): CaseResult {
        val name = dir.name
        val scratch = Files.createTempDirectory("gokt-nojdk")
        try {
            val path = JdkFree.withoutJava(System.getenv("PATH").orEmpty(), scratch)
            JdkFree.reachable(path)?.let { return CaseResult(name, Status.FAIL, FailKind.RUNTIME, "no jdk", "the JDK-less step can still reach $it: java must not be on PATH") }
            val env = mapOf("PATH" to path)
            val unset = setOf("JAVA_HOME", "JDK_HOME", "JAVA_TOOL_OPTIONS")
            val fmt = GoTool.exec(dir, env, unset, "gofmt", "-l", ".")
            if (fmt.exit != 0 || fmt.stdout.isNotBlank()) return CaseResult(name, Status.FAIL, FailKind.GOFMT, "gofmt", "gofmt -l lists:\n${fmt.stdout}${fmt.stderr}")
            val vet = GoTool.exec(dir, env, unset, "go", "vet", "./...")
            if (vet.exit != 0) return CaseResult(name, Status.FAIL, FailKind.VET, "go vet", vet.stdout + vet.stderr)
            val t = GoTool.exec(dir, env, unset, "go", "test", "-race", "-count=1", "./...")
            return if (t.exit == 0) CaseResult(name, Status.PASS, null, "go test (no jdk)") else CaseResult(name, Status.FAIL, FailKind.RUNTIME, "go test", t.stdout + t.stderr)
        } finally { scratch.toFile().deleteRecursively() }
    }

    /**
     * P-44: the file `export.out` of a library project names (relative to the project) the committed tree that `gokt export` wrote from it. The tree must be what an export writes now
     * (`export --check`), two exports must be byte-identical, every `.go` file must start with the generated-code comment, no import path may contain `gen/`, `--no-line` must remove
     * every `//line`, and the tree must be gofmt-clean and vet-clean (with `rt` resolved to the checkout, as the consumers of the repository do). Null when everything holds.
     */
    private fun exportStep(dir: Path): String? {
        val tree = dir.resolve(Files.readString(dir.resolve("export.out")).trim()).normalize()
        val check = gokt(dir, "export", "--out", tree.toString(), "--check")
        if (check.first != 0) return "gokt export --check: ${tree.fileName} is stale (run gokt export --out ${dir.relativize(tree)}):\n${check.second}${check.third}"
        val a = Files.createTempDirectory("gokt-export-a"); val b = Files.createTempDirectory("gokt-export-b"); val c = Files.createTempDirectory("gokt-export-c")
        try {
            for ((to, extra) in listOf(a to emptyList(), b to emptyList(), c to listOf("--no-line"))) {
                val r = gokt(dir, "export", "--out", to.toString(), *extra.toTypedArray())
                if (r.first != 0) return "gokt export failed:\n${r.second}${r.third}"
            }
            val first = files(a); val second = files(b)
            if (first.keys != second.keys) return "two exports wrote different files: ${(first.keys - second.keys) + (second.keys - first.keys)}"
            first.keys.firstOrNull { !first.getValue(it).contentEquals(second.getValue(it)) }?.let { return "$it differs between two exports of the same sources" }
            for ((rel, bytes) in first) if (rel.endsWith(".go") && !bytes.decodeToString().startsWith("// Code generated by gokotlin. DO NOT EDIT.")) return "$rel does not start with the generated-code comment"
            for ((rel, bytes) in first) if (rel.endsWith(".go") && Regex("""^\s*"[^"]*/gen/[^"]*"\s*$""", RegexOption.MULTILINE).containsMatchIn(bytes.decodeToString())) return "$rel imports a path with gen/"
            if (first.entries.none { it.key.endsWith(".go") && "\n//line " in it.value.decodeToString() }) return "the default export has no //line comments"
            files(c).entries.firstOrNull { it.key.endsWith(".go") && "//line " in it.value.decodeToString() }?.let { return "${it.key} has a //line comment although the export was made with --no-line" }
            // vet needs rt: a copy of the tree whose go.mod replaces it with the checkout
            val vetDir = Files.createTempDirectory("gokt-export-vet")
            try {
                copyTree(a, vetDir)
                val rt = bindDir.toAbsolutePath().resolveSibling("rt")
                Files.writeString(vetDir.resolve("go.mod"), Files.readString(vetDir.resolve("go.mod")) + "\nreplace ${GoldenRunner.RT_MODULE} => $rt\n")
                val fmt = GoTool.exec(vetDir, "gofmt", "-l", ".")
                if (fmt.exit != 0 || fmt.stdout.isNotBlank()) return "gofmt -l of the exported tree lists:\n${fmt.stdout}${fmt.stderr}"
                val vet = GoTool.exec(vetDir, "go", "vet", "./...")
                if (vet.exit != 0) return "go vet ./... of the exported tree:\n${vet.stdout}${vet.stderr}"
            } finally { vetDir.toFile().deleteRecursively() }
        } finally { listOf(a, b, c).forEach { it.toFile().deleteRecursively() } }
        return null
    }

    /**
     * P-379 phase 2 (ADR-0057): a project with a file `prod.check` and `prod.pgo` in its `gokt.yaml`. After the dev build there is no `gen/cmd/<app>/default.pgo`; `build --prod` copies the
     * profile (and a second one is up to date), the binary Go builds from it records `-pgo=`, a dev build removes the file again and is not up to date, `--pgo=<file>` copies another
     * profile, `--pgo=off` beats `prod.pgo`, and `--prod --export-check` is a usage error. Ends with a dev build. Null when everything holds.
     */
    private fun prodStep(dir: Path): String? {
        val profile = dir.resolve(Regex("""pgo:\s*(\S+)""").find(Files.readString(dir.resolve("gokt.yaml")))!!.groupValues[1])
        val app = Files.list(dir.resolve("gen/cmd")).use { s -> s.toList() }.single().fileName.toString()
        val installed = dir.resolve("gen/cmd/$app/default.pgo")
        fun run(vararg args: String): String? {
            val r = gokt(dir, *args)
            return if (r.first == 0) r.second + r.third else null
        }
        fun pgoOf(): String {
            val bin = Files.createTempFile("gokt-prod", "")
            try {
                val b = GoTool.exec(dir, "go", "build", "-o", bin.toString(), "./gen/cmd/$app")
                if (b.exit != 0) return "go build failed: ${b.stdout}${b.stderr}"
                return GoTool.exec(dir, "go", "version", "-m", bin.toString()).stdout.lines().firstOrNull { "-pgo=" in it }?.trim() ?: ""
            } finally { Files.deleteIfExists(bin) }
        }
        run("build") ?: return "gokt build failed"
        if (Files.exists(installed)) return "a dev build left $installed"
        if (pgoOf() != "") return "the binary of a dev build was built with a profile: ${pgoOf()}"
        val prod = run("build", "--prod") ?: return "gokt build --prod failed"
        if (!Files.isRegularFile(installed)) return "gokt build --prod did not write $installed:\n$prod"
        if (!Files.readAllBytes(installed).contentEquals(Files.readAllBytes(profile))) return "$installed is not the profile $profile"
        if (!pgoOf().contains("default.pgo")) return "go build after --prod did not use default.pgo: '${pgoOf()}'"
        if ("up to date" !in (run("build", "--prod") ?: return "second gokt build --prod failed")) return "a second gokt build --prod was not up to date"
        val dev = run("build") ?: return "gokt build after --prod failed"
        if ("up to date" in dev) return "a dev build after --prod was up to date"
        if (Files.exists(installed)) return "a dev build after --prod left $installed"
        if ("up to date" !in (run("build") ?: return "second dev gokt build failed")) return "a second dev build was not up to date"
        run("build", "--prod") ?: return "gokt build --prod after a dev build failed"
        if (!Files.isRegularFile(installed)) return "gokt build --prod after a dev build did not write $installed"
        val other = Files.createTempFile("gokt-other", ".pgo")
        try {
            Files.write(other, Files.readAllBytes(profile) + byteArrayOf(0))
            val flagged = run("build", "--pgo=$other") ?: return "gokt build --pgo=<file> failed"
            if ("up to date" in flagged) return "--pgo=<file> after --prod was up to date"
            if (!Files.readAllBytes(installed).contentEquals(Files.readAllBytes(other))) return "--pgo=<file> did not install that file"
        } finally { Files.deleteIfExists(other) }
        run("build", "--prod", "--pgo=off") ?: return "gokt build --prod --pgo=off failed"
        if (Files.exists(installed)) return "--pgo=off left $installed"
        val bad = gokt(dir, "build", "--prod", "--export-check")
        if (bad.first != 2) return "gokt build --prod --export-check exited ${bad.first}, expected 2:\n${bad.second}${bad.third}"
        run("build") ?: return "the closing dev build failed"
        return null
    }

    private fun files(root: Path): Map<String, ByteArray> = Files.walk(root).use { s ->
        s.filter { Files.isRegularFile(it) }.sorted().toList().associate { root.relativize(it).toString() to Files.readAllBytes(it) }
    }

    /** `gokt <args>` in [cwd] in process: (exit code, stdout, stderr); the bind module is the runner's. */
    private fun gokt(cwd: Path, vararg args: String): Triple<Int, String, String> {
        val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
        val code = Cli.execute(args.toList(), cwd, PrintStream(out, true), PrintStream(err, true), env = bindEnv())
        return Triple(code, out.toString(Charsets.UTF_8), err.toString(Charsets.UTF_8))
    }

    /**
     * P-43: a project with a committed `api.txt` must still have exactly that Go surface (`gokt api-check --strict`). Every directory `api-negative/<variant>/` is the project with the
     * Kotlin files below it replaced; its `api-check` must fail (exit 1) and print exactly the `-` / `+` lines of `<variant>/expected.diff`; with a file `additive` in the variant the
     * check must pass without `--strict` (still printing the lines) and fail with it. Null when everything holds, else the reason.
     */
    private fun apiCheck(dir: Path): String? {
        if (!Files.isRegularFile(dir.resolve("api.txt"))) return null
        val (code, out, err) = gokt(dir, "api-check", "--strict")
        if (code != 0) return "gokt api-check --strict failed (exit $code); run gokt api-dump if the change is intended:\n$out$err"
        val variants = dir.resolve("api-negative")
        if (!Files.isDirectory(variants)) return null
        for (v in Files.list(variants).use { s -> s.filter { Files.isDirectory(it) }.sorted().toList() }) {
            val copy = Files.createTempDirectory("gokt-api-negative")
            try {
                copyProject(dir, copy)
                copyTree(v.resolve("src"), copy.resolve("src"))
                val additive = Files.exists(v.resolve("additive"))
                val want = Files.readAllLines(v.resolve("expected.diff")).filter { it.isNotBlank() }
                fun diffLines(text: String) = text.lines().filter { it.startsWith("- ") || it.startsWith("+ ") }
                val loose = gokt(copy, "api-check")
                val strict = gokt(copy, "api-check", "--strict")
                for ((label, r) in listOf("" to loose, " --strict" to strict)) {
                    val got = diffLines(r.second + r.third)
                    if (got != want) return "variant ${v.fileName}: api-check$label printed\n${got.joinToString("\n")}\nexpected (expected.diff)\n${want.joinToString("\n")}\n${r.third}"
                }
                if (strict.first != 1) return "variant ${v.fileName}: api-check --strict exited ${strict.first}, expected 1"
                if (loose.first != (if (additive) 0 else 1)) return "variant ${v.fileName}: api-check exited ${loose.first}, expected ${if (additive) 0 else 1}"
            } finally { copy.toFile().deleteRecursively() }
        }
        return null
    }

    /** The project without `gen/`, `build/` and its negative variants, the relative `replace` targets of `go.mod` made absolute (the copy lives elsewhere). */
    private fun copyProject(from: Path, to: Path) {
        for (e in Files.list(from).use { s -> s.toList() }) {
            if (e.fileName.toString() in setOf("gen", "build", "api-negative")) continue
            if (e.fileName.toString() == "go.mod") {
                Files.writeString(to.resolve("go.mod"), Regex("""=>\s+(\.\.?/\S*)""").replace(Files.readString(e)) { m -> "=> " + from.resolve(m.groupValues[1]).normalize() })
            } else copyTree(e, to.resolve(e.fileName.toString()))
        }
    }

    private fun copyTree(from: Path, to: Path) {
        Files.walk(from).use { s -> s.forEach { src ->
            val dst = to.resolve(from.relativize(src).toString())
            if (Files.isDirectory(src)) Files.createDirectories(dst) else { Files.createDirectories(dst.parent); Files.copy(src, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
        } }
    }

    /** The environment of the gokt commands: the bind module of the checkout. */
    private fun bindEnv(): Map<String, String> = System.getenv() + ("GOKT_BIND_DIR" to bindDir.toString())

    /**
     * P-296 (ADR-0052): the fixtures (`src/testFixtures/kotlin`) are for the tests. After the tests passed, `gokt build` without them must leave no Go file of a fixture in `gen/`, and the
     * program (when the project has one) must not contain a symbol of a Go file that a fixture produced (`go tool nm`). P-809: the files that `gokt build` writes are, byte for byte, those of the
     * build with the tests. Null when that holds.
     */
    private fun productionHasNoFixtures(dir: Path, err: PrintStream, log: ByteArrayOutputStream): String? {
        val fixtureFiles = Files.walk(dir.resolve("src/testFixtures/kotlin")).use { s -> s.filter { it.toString().endsWith(".kt") }.map { it.fileName.toString().removeSuffix(".kt") + ".go" }.toList() }
        val generatedWithTests = Files.walk(dir.resolve("gen")).use { s -> s.filter { it.fileName.toString() in fixtureFiles }.toList() }
        if (generatedWithTests.isEmpty()) return "gokt test wrote no Go file for the fixtures ${fixtureFiles}"
        fun tree(): Map<String, String> = Files.walk(dir.resolve("gen")).use { s -> s.filter { Files.isRegularFile(it) }.sorted().toList().associate { dir.relativize(it).toString() to Files.readString(it) } }
        val withTests = tree()
        val built = try { build(dir, err, false, noCache = false) } catch (e: Exception) { return "gokt build without the tests: $e" }
        if (built != 0) return "gokt build without the tests failed:\n${log.toString().trim()}"
        tree().entries.firstOrNull { (name, text) -> withTests[name] != text }?.let { (name, _) -> return "$name differs between gokt build and gokt test (P-809)" }
        val left = Files.walk(dir.resolve("gen")).use { s -> s.filter { it.fileName.toString() in fixtureFiles }.map { dir.relativize(it).toString() }.toList() }
        if (left.isNotEmpty()) return "gokt build (no tests) left the fixture files in gen/: $left"
        val program = Files.list(dir.resolve("gen/cmd")).use { s -> s.toList() }.firstOrNull() ?: return null
        val bin = Files.createTempDirectory("gokt-fixtures-bin").resolve("program")
        try {
            val b = GoTool.exec(dir, "go", "build", "-o", bin.toString(), "./" + dir.relativize(program).toString().replace('\\', '/'))
            if (b.exit != 0) return "go build of the program failed:\n${b.stdout}${b.stderr}"
            val nm = GoTool.exec(dir, "go", "tool", "nm", bin.toString())
            val names = Files.walk(dir.resolve("src/testFixtures/kotlin")).use { s -> s.filter { it.toString().endsWith(".kt") }.toList() }
                .flatMap { f -> Regex("""(?m)^(?:class|object|fun|const val|val)\s+(?:<[^>]*>\s*)?([A-Za-z_][A-Za-z0-9_]*)""").findAll(Files.readString(f)).map { it.groupValues[1] }.toList() }
            names.firstOrNull { n -> nm.stdout.lineSequence().any { l -> l.contains(".$n") || l.contains(".${n.replaceFirstChar { c -> c.lowercase() }}") } }?.let { return "the program built by gokt build contains the fixture '$it' (go tool nm)" }
        } finally { bin.parent.toFile().deleteRecursively() }
        return null
    }

    /** `gokt build` of [dir] (P-252c: the native gokt resolves the project, the JVM of the runner compiles its request), with the tests and `--export-check` of the run. */
    /** The first difference between the warnings in [log], the output of the build, and `expected.warn`; null when there is none or no such file. */
    private fun warnings(dir: Path, log: String): String? {
        val file = dir.resolve("expected.warn")
        if (!Files.isRegularFile(file)) return null
        val want = Files.readAllLines(file).filter { it.isNotBlank() }
        val got = log.lines().filter { ".kt:" in it && ": warning: " in it }
        return if (want == got) null else "expected (expected.warn)\n${want.joinToString("\n")}\nactual\n${got.joinToString("\n")}"
    }

    private fun build(dir: Path, err: PrintStream, tests: Boolean, noCache: Boolean): Int {
        val args = listOf("build") + (if (tests) listOf("--tests") else emptyList()) + (if (exportCheck) listOf("--export-check") else emptyList()) + (if (noCache) listOf("--no-cache") else emptyList())
        return Cli.execute(args, dir, err, err, env = bindEnv())
    }

    /** Builds [dir] a second time (`--no-cache`) and compares `gen/` byte for byte with the first build (S6.7, DoD 6); null when identical, else the first difference. */
    private fun deterministic(dir: Path, kotlinTests: Boolean, err: PrintStream, log: ByteArrayOutputStream): String? {
        fun tree(): Map<String, ByteArray> = Files.walk(dir.resolve("gen")).use { s ->
            s.filter { Files.isRegularFile(it) }.sorted().toList().associate { dir.resolve("gen").relativize(it).toString() to Files.readAllBytes(it) }
        }
        val first = tree()
        val again = try { build(dir, err, kotlinTests, noCache = true) } catch (e: Exception) { return "second build: $e" }
        if (again != 0) return "second build failed:\n${log.toString().trim()}"
        val second = tree()
        if (first.keys != second.keys) return "the second build wrote other files: ${(first.keys - second.keys) + (second.keys - first.keys)}"
        val differs = first.keys.firstOrNull { !first.getValue(it).contentEquals(second.getValue(it)) } ?: return null
        return "gen/$differs differs between two builds of the same sources"
    }

    /** The reason to skip: a module of go.mod (other than the local rt) that is not in the module cache. */
    private fun missingModule(dir: Path): String? {
        val cache = GoTool.exec(dir, "go", "env", "GOMODCACHE").stdout.trim()
        val replaced = Files.readAllLines(dir.resolve("go.mod")).map { it.trim().removePrefix("replace").trim() }.filter { "=>" in it }.map { it.substringBefore("=>").trim().substringBefore(' ') }.toSet()
        for (line in Files.readAllLines(dir.resolve("go.mod")).map { it.trim().removePrefix("require").trim() }) {
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 2 || !parts[1].startsWith("v") || parts[0] == GoldenRunner.RT_MODULE || parts[0] in replaced) continue
            val escaped = parts[0].map { if (it.isUpperCase()) "!" + it.lowercaseChar() else it.toString() }.joinToString("")
            if (!Files.isDirectory(Path.of(cache, "$escaped@${parts[1]}"))) {
                return "${parts[0]}@${parts[1]} is not in the Go module cache ($cache) and the e2e runs are offline: run `go mod download ${parts[0]}` once"
            }
        }
        return null
    }
}

/** CLI entry: `--e2e <dir> --bind <dir> [--case <name>] [--export-check] [--determinism]`. Exit 1 on any FAIL. `--export-check` builds the projects as libraries whose exported names are a promise (the interop projects, P-37); `--determinism` builds each project twice and requires a byte-identical `gen/`. */
fun main(args: Array<String>) {
    fun opt(name: String) = args.indexOf(name).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    val root = Path.of(opt("--e2e") ?: "tests/e2e").toAbsolutePath()
    val bind = Path.of(opt("--bind") ?: "bind").toAbsolutePath()
    val only = opt("--case")?.takeIf { it.isNotBlank() }
    val results = StrictSkip.apply(E2eRunner(root, bind, "--export-check" in args, "--determinism" in args).runAll(only), StrictSkip.enabled())
    if (only != null && results.isEmpty()) { System.err.println("no e2e project '$only' in $root"); kotlin.system.exitProcess(2) }
    print(GoldenRunner.summary(results))
    kotlin.system.exitProcess(if (results.any { it.status == Status.FAIL }) 1 else 0)
}
