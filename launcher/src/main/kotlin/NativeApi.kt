import go.bytes.Buffer
import go.os.environ
import go.os.exec.command
import go.os.getenv
import go.os.mkdirTemp
import go.os.removeAll
import go.os.stderr
import go.path.filepath.clean
import go.path.filepath.isAbs
import go.path.filepath.join

/**
 * P-252b: `gokt api-dump` and `gokt api-check` (P-43, ADR-0030 section 5) of a toolchain that reads compile requests (ADR-0033 amendment "P-252"). Without `--dir` the project
 * is built in export mode (`--export-check`, a build through the request, nothing to do when `gen/` is up to date) and its `gen/` is described; with `--dir` that directory as it
 * is, without a JVM. The description is `gokt-api`'s (the `bind` module, Go already). The messages are the ones of the JVM CLI's `ApiDump` (cli/.../ApiDump.kt), which keeps its
 * copy for the JVM's other callers until P-252c.
 */

/** What `api-dump` / `api-check` read and write by default, in the project root. */
const val API_FILE = "api.txt"

/** `base.resolve(p).toAbsolutePath().normalize()`: an absolute [p] stands for itself. */
fun resolveAgainst(base: String, p: String): String = if (isAbs(p)) clean(p) else clean(join(base, p))

/** The value of [key] in the environment of the JVM compiler: this process' own, else what [bindEnvironment] would add ([extra], `KEY=value` lines). */
private fun envValue(key: String, extra: List<String>): String {
    val own = getenv(key)
    if (own.isNotEmpty()) return own
    return extra.lastOrNull { it.startsWith("$key=") }?.substringAfter("=") ?: ""
}

/**
 * The `gokt-api` binary (`ApiDump.find`): `GOKT_API`, else `gokt-api` next to the `gokt-bind` that `GOKT_BIND` names (`gokt setup` installs both), else built with
 * `go build ./cmd/gokt-api` from the `bind` module (`GOKT_BIND_DIR`, a checkout) into [work]. [bindEnv] is the binder's environment of the toolchain ([bindEnvironment]).
 * Null after a message when `go build` fails; a [GoktException] when none is known.
 */
fun findGoktApi(bindEnv: () -> List<String>, work: String): String? {
    val api = getenv("GOKT_API")
    if (api.isNotBlank() && isRegularFile(api)) return api
    val extra = bindEnv()
    val bind = envValue("GOKT_BIND", extra)
    if (bind.isNotBlank()) {
        val sibling = join(parentOf(bind), "gokt-api")
        if (isRegularFile(sibling)) return sibling
    }
    val bindDir = envValue("GOKT_BIND_DIR", extra)
    if (bindDir.isBlank()) {
        throw GoktException("gokt-api is unknown: set GOKT_API to the binary, or GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout (gokt setup installs it with gokt-bind)")
    }
    ensureDir(work)
    val out = join(absolute(work), "gokt-api")
    // P-759: no VCS stamp in the binary, as for gokt-bind (the bind module's sources decide it)
    val cmd = command("go", "build", "-buildvcs=false", "-o", out, "./cmd/gokt-api")
    cmd.dir = bindDir
    cmd.env = (environ() + listOf("GOWORK=off")).toMutableList()
    val text = Buffer()
    cmd.stdout = text
    cmd.stderr = text
    try {
        cmd.run()
    } catch (e: GoError) {
        if (cmd.processState == null) {
            note("cannot run go: ${e.message}. Is Go installed and on PATH?")
            return null
        }
        note("cannot build gokt-api in $bindDir:\n${text.string()}")
        return null
    }
    return out
}

/** Runs `gokt-api` [tool] with [args] in [dir] (`ApiDump.runTool`): its exit code and stdout, its stderr straight to this process'; null after a message when it cannot start. */
fun runGoktApi(tool: String, args: List<String>, dir: String): Pair<Int, String>? {
    val cmd = command(tool, *args.toTypedArray())
    cmd.dir = dir
    cmd.env = (environ() + goToolEnv(true)).toMutableList()
    val out = Buffer()
    cmd.stdout = out
    cmd.stderr = stderr
    try {
        cmd.run()
    } catch (e: GoError) {
        if (cmd.processState == null) {
            note("cannot run gokt-api: ${e.message}")
            return null
        }
        return Pair(cmd.processState!!.exitCode(), out.string())
    }
    return Pair(0, out.string())
}

/** `gokt-api dump` of the packages below [target] into [file] (`ApiDump.dumpTo`, used by `gokt export`); [work] is where `gokt-api` is built when it has to be. True on success. */
fun dumpApi(bindEnv: () -> List<String>, target: String, file: String, work: String): Boolean {
    val tool = try {
        findGoktApi(bindEnv, work)
    } catch (e: GoktException) {
        note(e.message ?: "gokt-api is unknown")
        null
    } ?: return false
    val r = runGoktApi(tool, listOf("dump", "-dir", target, "-out", file), target) ?: return false
    if (r.first != 0) go.fmt.fprint(stderr, r.second)
    return r.first == 0
}

/**
 * `gokt api-dump` / `gokt api-check` ([name]) in [cwd] (`ApiDump.run`): 0 ok, 1 a difference (check), a project that does not build or packages that do not load. `--out`
 * (dump) and `--api` (check) name the file, default `api.txt` in the project root (in [cwd] with `--dir` or outside a project).
 */
fun apiCommand(s: Settings, version: String, classpath: String, name: String, p: ParsedCommand, cwd: String, tui: gokotlin.tui.Tui?): Int {
    val root = try {
        findBuildRoot(cwd)
    } catch (e: GoktException) {
        null
    }
    val dir = p.flags["--dir"]
    val file = p.flags[if (name == "api-dump") "--out" else "--api"]
    val target: String
    if (dir == null) {
        val built = buildThroughRequest(s, version, classpath, ParsedCommand(mapOf("--export-check" to ""), emptyList()), false, cwd, tui)
        if (built.code != 0) return built.code
        target = built.project!!.gen
    } else {
        target = resolveAgainst(cwd, dir)
        if (!isDirectory(target)) throw GoktException("$dir is not a directory")
    }
    val apiFile = resolveAgainst(cwd, file ?: join(if (dir == null && root != null) root else cwd, API_FILE))
    val scratch = if (dir == null && root != null) null else mkdirTemp("", "gokt-api")
    try {
        val tool = findGoktApi({ bindEnvironment(s, version) }, scratch ?: join(root!!, "build", "gokt")) ?: return 1
        val args = if (name == "api-dump") listOf("dump", "-dir", target, "-out", apiFile)
        else listOf("check", "-dir", target, "-api", apiFile) + (if (p.has("--strict")) listOf("-strict") else emptyList())
        val r = runGoktApi(tool, args, target) ?: return 1
        if (r.first == 0) print(r.second) else go.fmt.fprint(stderr, r.second)
        if (r.first == 0 && name == "api-dump") {
            val rel = relativePath(cwd, apiFile)
            println("gokt: wrote ${if (rel == ".") apiFile else rel}")
        }
        return if (r.first == 0) 0 else 1
    } finally {
        if (scratch != null) removeAll(scratch)
    }
}
