import go.bytes.Buffer
import go.os.environ
import go.os.readFile
import go.os.exec.command
import go.os.getenv
import go.os.interrupt
import go.os.Signal
import go.os.signal.notify
import go.os.signal.stop
import go.os.stderr
import go.os.stdin
import go.os.stdout
import go.path.filepath.base
import go.path.filepath.clean
import go.path.filepath.join
import go.syscall.SIGTERM

/**
 * P-252a: `gokt build`, `gokt run` and `gokt test` of a toolchain that reads compile requests (ADR-0033 amendment "P-252"). Everything a build decides before it compiles
 * happens here, once: the project ([resolveProject]), the Go version check, the go.work hint, the tags and `bind.transitive`, the digest of the inputs and the no-op decision
 * ([projectDigest], P-04, P-251), the `go.mod` preparation for the libraries ([prepareGoMod]); the JVM gets a compile request and only compiles ([compileViaJvm]); then the
 * tail: the `go.mod` completion ([completeGoMod]), the record of the build (with the program the JVM named, so that `gokt run` after a skipped compile needs no JVM), and the
 * program of `run` (`go build`, then the binary) or `go test` with the arguments of [goTestCommandArgs]. The messages are the JVM CLI's (cli/.../Main.kt, `Gokt`).
 */

/** A command line that the table rejects (`Cli.parse`): `gokt: <message>`, the usage line, exit 2. */
class UsageProblem(message: String) : Exception(message)

/**
 * The options of a command as `Cli.parse` reads them: the last value of each flag, and the arguments after `--` (run, test, debug). [repeated] holds every value of each flag in
 * order (`gokt debug --break A.kt:1 --break B.kt:2`, P-252b).
 */
class ParsedCommand(val flags: Map<String, String>, val program: List<String>, val repeated: Map<String, List<String>> = emptyMap()) {
    fun has(name: String): Boolean = flags.containsKey(name)

    /** Every value of [name], in the order of the command line. */
    fun all(name: String): List<String> = repeated[name] ?: emptyList()
}

fun parseCommandLine(c: Command, args: List<String>): ParsedCommand {
    val dashes = args.indexOf("--")
    if (dashes >= 0 && !c.passthrough) throw UsageProblem("gokt ${c.name} takes no program arguments after --")
    val rest = if (dashes >= 0) args.take(dashes) else args
    val flags = HashMap<String, String>() // lookups only
    val repeated = HashMap<String, List<String>>() // lookups only
    var i = 0
    while (i < rest.size) {
        val a = rest[i++]
        if (!a.startsWith("--")) throw UsageProblem("unexpected argument '$a' for gokt ${c.name}")
        val name = a.substringBefore("=")
        val flag = c.flags.firstOrNull { it.name == name } ?: throw UsageProblem("unknown option '$a' for gokt ${c.name}")
        if (flag.value == null) {
            if (a.contains("=")) throw UsageProblem("${flag.name} takes no value")
            flags[name] = ""
        } else if (a.contains("=")) {
            flags[name] = a.substringAfter("=")
        } else {
            val v = rest.getOrNull(i)
            if (v == null || v.startsWith("--")) throw UsageProblem("${flag.name} needs a value ${flag.value}")
            i++
            flags[name] = v
        }
        repeated[name] = (repeated[name] ?: emptyList()) + flags[name]!!
    }
    return ParsedCommand(flags, if (dashes >= 0) args.drop(dashes + 1) else emptyList(), repeated)
}

/** `a,b` -> `[a, b]` (`Gokt.parseTags`): a tag is letters, digits, `_` and `.`; [what] names the source in the message. */
fun parseTags(text: String, what: String): List<String> {
    val out = ArrayList<String>()
    for (raw in text.split(",")) {
        val t = raw.trim()
        if (t.isEmpty()) continue
        for (c in t) {
            if (!(c.isLetterOrDigit() || c == '_' || c == '.')) throw GoktException("$what needs Go build tags (letters, digits, _ and .) separated by commas, got '$t'")
        }
        out.add(t)
    }
    return out
}

/** The minor of `go1.26.11`, `go1.27rc1`; null when [version] is not a Go 1 version (`GoVersionCheck.minor`). */
fun goVersionMinor(version: String): Int? {
    val v = version.trim()
    if (!v.startsWith("go1.")) return null
    var end = 4
    while (end < v.length && v[end] >= '0' && v[end] <= '9') end++
    if (end == 4) return null
    return v.substring(4, end).toIntOrNull()
}

/** The supported Go range (P-50, ADR-0034): the problem of [version], or null when it is supported or cannot be read (`GoVersionCheck.problem`). */
fun goVersionProblem(version: String): String? {
    val minor = goVersionMinor(version) ?: return null
    return if (minor < 26) "Go 1.26 or newer required (found ${version.trim()}); install it from https://go.dev/dl/ and make sure it is first on PATH" else null
}

/** `--bind-transitive=<0|1>` (`Cli.bindTransitive`); null when absent. */
fun transitiveFlagOf(p: ParsedCommand): Boolean? {
    val v = p.flags["--bind-transitive"] ?: return null
    if (v == "1") return true
    if (v == "0") return false
    throw UsageProblem("--bind-transitive needs 0 or 1, got '$v'")
}

/** `--tags a,b` (`Cli.tags`); null when absent. */
fun tagFlagOf(p: ParsedCommand): List<String>? {
    val v = p.flags["--tags"] ?: return null
    try {
        return parseTags(v, "--tags")
    } catch (e: GoktException) {
        throw UsageProblem(e.message ?: "bad --tags")
    }
}

/** The Go build tags (`Gokt.resolveTags`, P-128): the flag, `GOKT_TAGS`, `build.tags` of `gokt.yaml`; distinct and sorted. A bad `GOKT_TAGS` is a [GoktException]. */
fun buildTags(flag: List<String>?, config: GoktYaml): List<String> {
    val variable = getenv("GOKT_TAGS")
    val tags = flag ?: (if (variable.isNotBlank()) parseTags(variable, "GOKT_TAGS") else null) ?: config.buildTags
    return tags.distinct().sorted()
}

/**
 * P-379 phase 2 (ADR-0057): the profile of the build in the directory of every main package, `gen/cmd/<app>/default.pgo`, where `go build` (`-pgo=auto`) finds it; without a
 * profile a `default.pgo` of an earlier build is removed, so that a dev build of `gen/` is not silently PGO. One profile per project: the main packages of gen/cmd share it.
 */
fun applyProfile(project: ResolvedProject, profile: String?) {
    val cmd = join(project.gen, "cmd")
    val bytes = if (profile == null) null else readFile(profile)
    for (name in listNames(cmd)) {
        val dir = join(cmd, name)
        if (!isDirectory(dir)) continue
        val target = join(dir, PGO_FILE)
        if (bytes == null) {
            if (exists(target)) go.os.remove(target)
        } else if (!isRegularFile(target) || sha256Hex(readFile(target)) != sha256Hex(bytes)) {
            go.os.writeFile(target, bytes, go.os.FileMode("644".toInt(8)))
        }
    }
}

/** What the build of `build`, `run` or `test` leaves for the tail: the exit code, the project, the program's package (`./gen/cmd/app`, null for a library) and the tags. */
class BuiltProject(val code: Int, val project: ResolvedProject?, val program: String?, val tags: List<String>)

/** The `last-build` record of a build through a compile request: the digest, `gen/` as the build left it, and the program the JVM named (`-` for a library). */
fun storeBuildRecord(project: ResolvedProject, digest: NativeDigest, program: String?) {
    writeText(join(project.work, "last-build"), "inputs ${digest.value}\ngen ${treeDigest(project.gen)}\nprogram ${program ?: "-"}\n")
}

/** Forgets the last build (`BuildDigest.forget`): the next one compiles. */
fun forgetBuildRecord(project: ResolvedProject) {
    val f = join(project.work, "last-build")
    if (exists(f)) go.os.remove(f)
}

/**
 * The build part of `build`, `run` and `test` (`Gokt.build`): resolve, check, decide, compile through the request, complete `go.mod`, record. [cwd] is the physical working
 * directory, [classpath] the toolchain's. With [debug] (`gokt debug`, `build --debug`, P-252b) the `//line` paths are absolute, a different build for the digest.
 */
fun buildThroughRequest(s: Settings, version: String, classpath: String, p: ParsedCommand, tests: Boolean, cwd: String, tui: gokotlin.tui.Tui?, debug: Boolean = false): BuiltProject {
    val transitiveFlag = transitiveFlagOf(p)
    val tagFlag = tagFlagOf(p)
    val exportCheck = p.has("--export-check")
    val prod = p.has("--prod")
    if (prod && exportCheck) throw UsageProblem("--prod and --export-check do not combine: a library built for export is never a prod build (ADR-0057)")
    val project = resolveProject(cwd, tests) { m, v, by -> goModDownloadDir(findBuildRoot(cwd), m, v, by) }
    if (project.root != clean(cwd) || verboseOutput()) note("project ${project.root}")
    val goVersion = goToolchainVersion()
    val problem = if (goVersion == null) null else goVersionProblem(goVersion)
    if (problem != null) {
        note(problem)
        return BuiltProject(1, project, null, emptyList())
    }
    val hint = try {
        goWorkHint(project.root, getenv("GOWORK"))
    } catch (e: NoNativeDecision) {
        null
    }
    if (hint != null) note(hint)
    val env = { k: String -> getenv(k) }
    val transitive = resolveTransitive(transitiveFlag, project.config, env)
    val tags = buildTags(tagFlag, project.config)
    val pgoFlag = p.flags["--pgo"]
    val profile = resolveProfile(prod, pgoFlag, project, cwd)
    // P-401 (ADR-0057): `--prod` compiles the program as a closed world unless `prod.devirtualize: false`; with neither that nor a profile it is a dev build
    val devirtualize = devirtualizes(prod, exportCheck, project.config)
    if (prod && profile == null && !devirtualize) note("--prod without a profile (prod.pgo in gokt.yaml, or --pgo=<file>) and with prod.devirtualize: false: this build is the same as without --prod")
    val flags = BuildFlags(debug, tests, exportCheck, p.has("--no-cache"), transitiveFlag, tagFlag, prod, pgoFlag)
    val toolchain = try {
        toolchainOf(version, classpath)
    } catch (e: NoNativeDecision) {
        null
    }
    val before = if (toolchain == null) null else projectDigest(project, flags, transitive, tags, toolchain, goVersion, profile)
    if (!flags.noCache && before != null) {
        val record = lastBuild(project.root)
        val program = if (record == null) null else recorded(record, "program")
        if (record != null && program != null && recorded(record, "inputs") == before.value && recorded(record, "gen") == treeDigest(project.gen)) {
            note(UP_TO_DATE)
            return BuiltProject(0, project, if (program == "-") null else program, tags)
        }
    }
    forgetBuildRecord(project)
    // P-238 (GK-059): go.mod and go.sum hold the libraries' modules before a Go name is resolved or a package is bound
    if (!prepareGoMod(project)) return BuiltProject(1, project, null, tags)
    // P-493: after prepareGoMod, which raises rt to what the libraries require
    if (!checkRtVersion(project.root, goVersionOf(version), getenv("GOWORK"))) return BuiltProject(1, project, null, tags)
    writeSourceRoots(project)
    // P-253: the Go packages are bound and their stubs written here; the request names the stubs, so the JVM runs no go list and no gokt-bind. P-260: a toolchain of another
    // version is refused here, before a JVM starts (it would refuse a request without stubs, and the stubs of this gokt do not fit its compiler)
    val binder = projectBinder(s, version, classpath, project, transitive, tags, goVersion)
    val stubs = compileStubs(binder, project) ?: return BuiltProject(1, project, null, tags)
    val compiled = compileViaJvm(s, version, classpath, project, CompileOptions(transitive, tags, exportCheck, if (debug) "absolute" else "relative", null, stubs.files, flags.noCache, devirtualize), tui)
    ideStubsAfterCompile(binder, project)
    val response = compiled.second
    if (compiled.first != 0 || response == null) return BuiltProject(if (compiled.first == 0) 2 else compiled.first, project, null, tags)
    val program = response.program?.let { "./$it" }
    applyProfile(project, profile)
    // P-670: before the completion of go.sum and the type check, which both import rt
    restoreRtRequire(project.root, goVersionOf(version), getenv("GOWORK"))
    // P-179 (GK-041): the indirect requirements and the checksums of the libraries' Go modules, so that a plain `go build` of gen/ works; a failure is a warning and keeps the next build from being skipped
    // P-264 (GK-099): also a project without libraries, when go.sum lacks the hash of a module go.mod requires (rt after `rm go.sum`); a complete project starts no go process here
    if (project.libraries.isNotEmpty() || goSumLacksModules(project.root)) {
        val goMod = join(project.root, "go.mod")
        val goSum = join(project.root, "go.sum")
        val was = if (isRegularFile(goMod)) readText(goMod) else null
        val sumWas = if (isRegularFile(goSum)) readText(goSum) else null
        val warning = completeGoMod(project.root, tests, tags)
        if (warning != null) {
            note("warning: $warning")
            return BuiltProject(0, project, program, tags)
        }
        if (was != null && isRegularFile(goMod) && readText(goMod) != was) note("go.mod now lists the indirect requirements of the dependencies' Go modules (go.sum completed too)")
        else if (isRegularFile(goSum) && readText(goSum) != sumWas) note("go.sum now lists the checksums of the Go modules of the generated packages")
    }
    // P-426: the generated Go must type-check; a failure is the compiler's (exit 1) and is not recorded, so that the next build checks again instead of reporting "up to date"
    if (!typeCheckGenerated(binder, project, tests)) return BuiltProject(1, project, null, tags)
    // go list may have completed go.mod and go.sum (-mod=mod): record the inputs as they are now, unless the sources moved during the build
    if (before != null && toolchain != null) {
        val after = projectDigest(project, flags, transitive, tags, toolchain, goVersion, profile)
        if (after != null && after.parts.firstOrNull { it.first == "sources" }?.second == before.parts.firstOrNull { it.first == "sources" }?.second) storeBuildRecord(project, after, program)
    }
    return BuiltProject(0, project, program, tags)
}

/** `GOKT_TYPECHECK=0` turns the type check of the generated Go (P-426) off, for an emergency; any other value, or none, leaves it on. */
fun typeCheckEnabled(): Boolean = getenv("GOKT_TYPECHECK") != "0"

/** At most this many problems of the generated Go are shown (P-426). */
const val TYPECHECK_LIMIT = 10

/**
 * P-426: type-checks the packages below `gen/` of [project] (`gokt-bind -check`: go/types, the dependencies from the build cache). A package that does not check is a compiler bug:
 * the problems with the Go position and the Kotlin origin, then a request for a bug report, false (exit 1). True when it checks, when nothing could be checked (the `go` command
 * says why itself) or with `GOKT_TYPECHECK=0`; a gokt-bind that cannot be run is a warning only.
 */
fun typeCheckGenerated(binder: GoBinder, project: ResolvedProject, tests: Boolean): Boolean {
    if (!typeCheckEnabled() || !isDirectory(join(project.root, "gen"))) return true
    val result = try {
        binder.typeCheck(listOf("./gen/..."), tests, TYPECHECK_LIMIT)
    } catch (e: Exception) {
        note("warning: the generated Go was not type-checked: ${e.message}")
        return true
    }
    if (result.first == 0) return true
    if (result.first != 3) {
        note("warning: the generated Go was not type-checked (gokt-bind -check exited with ${result.first}):\n${result.second}")
        return true
    }
    note("internal error: the compiler generated Go that does not type-check (a gokotlin bug, not a problem of your sources):\n${result.second}\nPlease report it at https://github.com/CaspianVahagn/gokotlin/issues with the Kotlin source and this output (GOKT_TYPECHECK=0 skips this check).")
    return false
}

/** The exit code of [name] with [args] in [dir] with this process' stdio and [extraEnv] added; null with the reason on [why] when it cannot be started. Signals reach the child. */
fun runForeground(name: String, args: List<String>, extraEnv: List<String>, dir: String, why: StringBuilder): Int? {
    val cmd = command(name, *args.toTypedArray())
    cmd.dir = dir
    cmd.env = (environ() + extraEnv).toMutableList()
    cmd.stdin = stdin
    cmd.stdout = stdout
    cmd.stderr = stderr
    try {
        cmd.start()
    } catch (e: GoError) {
        why.append(e.message)
        return null
    }
    val signals = Chan<Signal?>(4)
    notify(signals, interrupt!!, SIGTERM)
    go {
        for (sig in signals) cmd.process!!.signalResult(sig!!)
    }
    cmd.waitResult()
    stop(signals)
    val code = cmd.processState!!.exitCode()
    return if (code < 0) 130 else code // -1: the child was killed by a signal
}

/**
 * `go mod download` before `go build` / `go test` (P-89, `Gokt.fetchModules`): it fetches the modules of the project without the `go: downloading ...` lines; its output is shown only
 * when it fails or with `GOKT_VERBOSE=1`. A failure is not final here: the command that follows reports it again.
 */
fun fetchModules(root: String) {
    val cmd = command("go", "mod", "download")
    cmd.dir = root
    cmd.env = (environ() + goToolEnv(false)).toMutableList()
    val out = Buffer()
    cmd.stdout = out
    cmd.stderr = out
    var failed = false
    try {
        cmd.run()
    } catch (e: GoError) {
        if (cmd.processState == null) return // the command that follows reports a missing go
        failed = true
    }
    val text = out.string().trimEnd()
    if ((failed || verboseOutput()) && text.isNotEmpty()) eprintln(text)
}

/**
 * `gokt run args` (`Gokt.run`, P-167): the program is built with `go build` (the tags of the build) to `build/gokt/run/<name>` and started directly with the stdio of this process;
 * the exit code is the program's. The project's [lock] (P-761) is given up before the program starts. 1 is a build that failed or nothing to run, 127 is `go` or the program that cannot be started.
 */
fun runProgram(project: ResolvedProject, program: String?, args: List<String>, tags: List<String>, lock: ProjectLock): Int {
    if (program == null) {
        note("nothing to run: no file declares fun main")
        return 1
    }
    fetchModules(project.root)
    val binary = join(project.work, "run", base(program))
    ensureDir(parentOf(binary))
    val why = StringBuilder()
    val built = runForeground("go", listOf("build", "-o", binary) + tagArgs(tags) + listOf(program), goToolEnv(false), project.root, why)
    if (built == null) {
        note("cannot run go: ${why.toString()}. Is Go installed and on PATH?")
        return 127
    }
    if (built != 0) return 1
    lock.release() // the program may run for long; it does not need gen/
    val code = runForeground(binary, args, emptyList(), project.root, why)
    if (code == null) {
        note("cannot start $binary: ${why.toString()}")
        return 127
    }
    return code
}

/** `gokt test -- <go test args>` (`Gokt.test`, P-45): `go test [-tags=...]` with [goTestCommandArgs] in the project, `GOWORK=off`; the exit code of `go test`, 127 when go is missing. */
fun runGoTest(project: ResolvedProject, args: List<String>, tags: List<String>): Int {
    fetchModules(project.root)
    val why = StringBuilder()
    val code = runForeground("go", listOf("test") + tagArgs(tags) + goTestCommandArgs(args), goToolEnv(true), project.root, why)
    if (code == null) {
        note("cannot run go: ${why.toString()}. Is Go installed and on PATH?")
        return 127
    }
    return code
}

/**
 * `gokt build|run|test|debug|export|api-dump|api-check` with a toolchain that reads compile requests: the build ([buildThroughRequest]), then the program, `go test`, the debug
 * binary and Delve ([debugProgram], P-252b); `export` ([exportCommand]) and `api-*` ([apiCommand]) have flows of their own. A usage problem is `gokt: <message>`, the usage line
 * and exit 2; a project problem `gokt: <message>` and exit 1.
 */
fun requestCommand(s: Settings, version: String, classpath: String, c: Command, args: List<String>, tui: gokotlin.tui.Tui?): Int {
    var lock: ProjectLock? = null
    try {
        val p = parseCommandLine(c, args)
        val cwd = try {
            physicalCwd()
        } catch (e: NoNativeDecision) {
            throw GoktException(e.message ?: "the working directory cannot be resolved")
        }
        // P-761: one command at a time writes and reads gen/ of a project (`api-check --dir` may run outside one)
        val root = try { findBuildRoot(cwd) } catch (e: GoktException) { null }
        if (root != null && "--dir" !in p.flags) lock = lockProject(root) // `--dir` reads that directory and writes nothing here
        // P-252b: the commands that do more than a build
        if (c.name == "export") return exportCommand(s, version, classpath, p, cwd, tui)
        if (c.name == "api-dump" || c.name == "api-check") return apiCommand(s, version, classpath, c.name, p, cwd, tui)
        val debug = c.name == "debug" || p.has("--debug")
        val built = buildThroughRequest(s, version, classpath, p, c.name == "test" || p.has("--tests"), cwd, tui, debug)
        if (built.code != 0) return built.code
        val project = built.project!!
        if (c.name == "run") return runProgram(project, built.program, p.program, built.tags, lock!!)
        if (c.name == "test") {
            val missing = missingTestFiles(project)
            if (missing != null) {
                forgetBuildRecord(project) // the next run compiles again
                note(missing)
                return 1
            }
            return runGoTest(project, p.program, built.tags)
        }
        if (c.name == "debug") return debugProgram(project, built.program, p, built.tags, lock!!)
        if (debug) {
            // `gokt build --debug`: the binary of the program, built for stepping
            if (built.program == null) {
                println("gokt: a library has no binary; the generated Go carries absolute //line paths")
                return 0
            }
            val binary = debugBinary(project, built.program, built.tags) ?: return 1
            println(binary)
        }
        return 0
    } catch (e: UsageProblem) {
        note(e.message ?: "usage")
        eprintln("usage: gokt ${c.name} ${c.synopsis}  (gokt ${c.name} --help)")
        return 2
    } finally {
        lock?.release()
    }
}

/**
 * P-761: every test source becomes a `_test.go` file; a `gen/` without one, before `go test`, is a build that lost the tests, which `go test` would report as
 * `[no test files]` and pass.
 */
fun missingTestFiles(project: ResolvedProject): String? {
    if (project.testSources.isEmpty() || regularFilesBelow(project.gen) { false }.any { it.endsWith("_test.go") }) return null
    val count = project.testSources.size
    return "no tests to run: the project has $count test source file${if (count == 1) "" else "s"} below ${project.config.testSource}, but gen/ holds no _test.go file " +
        "(was it changed while this command ran?); run the command again"
}

/**
 * The hidden `gokt build-request [build options]` (P-252a): the compile request that `gokt build` with these options would send from the working directory, on stdout. Nothing
 * is written and no JVM starts; a `module:` dependency is fetched as for a build. A problem is `gokt: <message>` and exit 1 (2 for a bad option).
 */
fun buildRequestCommand(args: List<String>): Int {
    val c = CommandTable.find("build")!!
    try {
        val p = parseCommandLine(c, args)
        val cwd = physicalCwd()
        val tests = p.has("--tests")
        val project = resolveProject(cwd, tests) { m, v, by -> goModDownloadDir(findBuildRoot(cwd), m, v, by) }
        val transitiveFlag = transitiveFlagOf(p)
        val tagFlag = tagFlagOf(p)
        val transitive = resolveTransitive(transitiveFlag, project.config) { k -> getenv(k) }
        val tags = buildTags(tagFlag, project.config)
        print(compileRequestJson(project, CompileOptions(transitive, tags, p.has("--export-check"), if (p.has("--debug")) "absolute" else "relative", devirtualize = devirtualizes(p.has("--prod"), p.has("--export-check"), project.config))))
        return 0
    } catch (e: UsageProblem) {
        note(e.message ?: "usage")
        return 2
    } catch (e: NoNativeDecision) {
        note(e.message ?: "cannot resolve the project")
        return 1
    }
}
