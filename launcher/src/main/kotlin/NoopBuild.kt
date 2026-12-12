import go.bytes.Buffer
import go.crypto.sha256.sum256
import go.os.exec.command
import go.os.getenv
import go.os.getwd
import go.os.lstatResult
import go.os.readDirResult
import go.os.readFile
import go.os.sameFile
import go.os.statResult
import go.path.filepath.clean
import go.path.filepath.evalSymlinksResult
import go.path.filepath.isAbs
import go.path.filepath.join
import go.path.filepath.relResult
import go.unicode.utf8.validString

/**
 * P-251: `gokt build` with nothing to do is decided here, without a JVM. The JVM compiler records a digest of the inputs of every successful build in
 * `build/gokt/last-build` (cli/.../BuildDigest.kt, P-04); this file computes the same digest with the same definition, and when it and the untouched `gen/` match the
 * record, the native `gokt` prints what the JVM prints for a skipped build and ends. ADR-0033 amendment (P-251): the launcher owns the no-op decision.
 *
 * Any doubt hands the build to the JVM as before ([NoNativeDecision]): an option this file does not know, a missing record, an unreadable file, a `module:` dependency (its version
 * is resolved with `go mod download`), a name the two sides might order or spell differently, Windows. A wrong "up to date" is the one outcome that must never happen; a needless
 * JVM start only costs time. The digest parts are the JVM's ([digestParts]); cli/.../NativeDigestTest.kt compares the two on the e2e apps, a workspace and a path dependency,
 * and each input that changes the JVM digest. Only `build` is decided here: `run` and `test` go on to `go build` / `go test` with the arguments of the JVM CLI, which P-252 moves.
 */
class NoNativeDecision(reason: String) : Exception(reason)

fun doubt(reason: String): Nothing = throw NoNativeDecision(reason)

/** `FORMAT` of cli/.../BuildDigest.kt: the JVM bumps it when the set of inputs changes, and a record of another format never equals a digest of this one. */
const val BUILD_DIGEST_FORMAT = 5

/** What `gokt build` prints when nothing changed, the JVM's line (cli/.../Main.kt, `Gokt.build`). */
const val UP_TO_DATE = "gen/ is up to date (no input changed since the last build; --no-cache builds anyway)"

/** `BindingCache.ENV_KEYS`: the `go` environment that changes `go list` (Q36). */
val DIGEST_ENV_KEYS = listOf("GOFLAGS", "GOTOOLCHAIN", "GOPROXY")

/** The options of `gokt build` that the digest depends on; null fields are absent options. */
class BuildFlags(
    val debug: Boolean,
    val tests: Boolean,
    val exportCheck: Boolean,
    val noCache: Boolean,
    val bindTransitive: Boolean?,
    val tags: List<String>?,
)

/**
 * The options of `gokt build` as `Cli.parse` reads them (`--name value`, `--name=value`, the last one wins), or null for anything else: an option this file does not know
 * (a new one may change the digest), a positional argument, `--`, a bad value. The JVM then says what is wrong.
 */
fun parseBuildFlags(args: List<String>): BuildFlags? {
    var debug = false
    var tests = false
    var exportCheck = false
    var noCache = false
    var transitive: Boolean? = null
    var tags: List<String>? = null
    var i = 0
    while (i < args.size) {
        val a = args[i++]
        if (!a.startsWith("--") || a == "--") return null
        val name = a.substringBefore("=")
        val inline = a.contains("=")
        if (name == "--debug" || name == "--tests" || name == "--export-check" || name == "--no-cache") {
            if (inline) return null
            if (name == "--debug") debug = true
            if (name == "--tests") tests = true
            if (name == "--export-check") exportCheck = true
            if (name == "--no-cache") noCache = true
            continue
        }
        if (name != "--bind-transitive" && name != "--tags") return null
        val v: String
        if (inline) {
            v = a.substringAfter("=")
        } else {
            if (i >= args.size || args[i].startsWith("--")) return null
            v = args[i++]
        }
        if (name == "--bind-transitive") {
            transitive = if (v == "1") true else if (v == "0") false else return null
        } else {
            tags = parseTagList(v) ?: return null
        }
    }
    return BuildFlags(debug, tests, exportCheck, noCache, transitive, tags)
}

/** `a,b` -> `[a, b]` as `Gokt.parseTags`; null for a tag that is not ASCII letters, digits, `_` and `.` (the JVM accepts more letters, or rejects the value: it decides). */
fun parseTagList(text: String): List<String>? {
    val out = ArrayList<String>()
    for (raw in text.split(",")) {
        val t = raw.trim()
        if (t.isEmpty()) continue
        if (!isTag(t)) return null
        out.add(t)
    }
    return out
}

// ---- files, as java.nio sees them

fun sha256Hex(bytes: ByteArray): String = hex(sum256(bytes))

fun sha256Text(text: String): String = sha256Hex(text.encodeToByteArray())

/** True for a regular file, following a symbolic link (`Files.isRegularFile`). */
fun isRegularFile(path: String): Boolean {
    // `statResult(path).getOrNull()?.mode()?.isRegular()` is not compiled yet: a nullable Go named value type (`FileMode?`) is unsupported (finding of P-251)
    val info = statResult(path).getOrNull() ?: return false
    return info.mode().isRegular()
}

private fun fileSha(path: String): String = sha256Hex(readFile(path))

/** sha256 of the file at [path], `absent` when there is no regular file. */
private fun hashOrAbsent(path: String): String = if (isRegularFile(path)) fileSha(path) else "absent"

/**
 * The regular files that `Files.walk(start)` with `Files.isRegularFile` finds: no symbolic link to a directory is followed (a start that is one yields nothing), a link to a
 * file counts. Directories for which [skip] is true are not entered. Unsorted.
 */
fun regularFilesBelow(start: String, skip: (String) -> Boolean): List<String> {
    val out = ArrayList<String>()
    val info = lstatResult(start).getOrNull() ?: doubt("cannot read $start")
    if (!info.isDir()) {
        if (isRegularFile(start)) out.add(start)
        return out
    }
    collectFiles(start, skip, out)
    return out
}

private fun collectFiles(dir: String, skip: (String) -> Boolean, out: MutableList<String>) {
    val entries = readDirResult(dir).getOrNull() ?: doubt("cannot read the directory $dir")
    for (e in entries) {
        val p = join(dir, e!!.name())
        if (e.isDir()) {
            if (!skip(p)) collectFiles(p, skip, out)
        } else if (isRegularFile(p)) {
            out.add(p)
        }
    }
}

/**
 * [path] relative to [base] with `/`, as `base.relativize(path).toString().replace('\\', '/')`. The JVM sorts some of these as UTF-16 strings and hashes their UTF-8: a name
 * that is no valid UTF-8 or holds a code point from U+E000 up (where UTF-16 and UTF-8 order differ) is a doubt.
 */
fun relSlash(base: String, path: String): String {
    val rel = if (path == base) "" else relResult(base, path).getOrNull() ?: doubt("$path is not below $base")
    checkName(rel)
    return rel.replace("\\", "/")
}

private fun checkName(name: String) {
    if (!validString(name)) doubt("a file name that is not UTF-8")
    for (c in name) if (c.code >= 0xE000) doubt("a file name with a character from U+E000 up")
}

/** The `.kt` files below [dir], sorted as `ProjectLayout` sorts paths (their bytes). */
fun kotlinFilesBelow(dir: String): List<String> = regularFilesBelow(dir) { false }.filter { it.endsWith(".kt") }.sorted()

/** `BuildDigest.treeDigest`: sha256 over the sorted `<relative path> <sha256>` lines of every file below [dir], `absent` when it is no directory. */
fun treeDigest(dir: String): String {
    if (!isDirectory(dir)) return "absent"
    val lines = regularFilesBelow(dir) { false }.map { "${relSlash(dir, it)} ${fileSha(it)}" }.sorted()
    return sha256Text(lines.joinToString("\n"))
}

/** `base.resolve(p).normalize()`: an absolute [p] stands for itself. */
private fun resolveClean(base: String, p: String): String = if (isAbs(p)) clean(p) else clean(join(base, p))

// ---- LocalReplaces (compiler/driver/src/shared/kotlin/gokotlin/driver/LocalReplaces.kt)

/** The first word of [s] as `split(Regex("\\s+")).first()` (Java's `\s`: space, tab, the line breaks, vertical tab, form feed). */
private fun firstWord(s: String): String {
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C') break
        i++
    }
    return s.substring(0, i)
}

/** `LocalReplaces.targets`: the targets of the local `replace` directives of [moduleDir]`/go.mod`, as written, sorted and distinct. */
fun localReplaceTargets(moduleDir: String): List<String> {
    val goMod = join(moduleDir, "go.mod")
    if (!isRegularFile(goMod)) return emptyList()
    val found = ArrayList<String>()
    var inBlock = false
    for (raw in readText(goMod).lines()) {
        var line = raw.substringBefore("//").trim()
        if (line.isEmpty()) continue
        if (inBlock) {
            if (line == ")") {
                inBlock = false
                continue
            }
        } else if (line == "replace (" || line == "replace(") {
            inBlock = true
            continue
        } else if (line.startsWith("replace ") || line.startsWith("replace\t")) {
            line = line.removePrefix("replace").trim()
        } else {
            continue
        }
        val arrow = line.indexOf("=>")
        if (arrow < 0) continue
        val right = firstWord(line.substring(arrow + 2).trim()).trimStart('"', '`').trimEnd('"', '`')
        if (right == "." || right == ".." || right.startsWith("./") || right.startsWith("../") || right.startsWith("/")) {
            checkName(right)
            found.add(right)
        }
    }
    return found.distinct().sorted()
}

/** `LocalReplaces.digest`: the targets and the files below each (relative path and content; `.git`, and `gen/` and `build/` of [moduleDir] skipped). */
fun localReplacesDigest(moduleDir: String): String {
    val base = clean(moduleDir)
    val skipped = listOf(join(base, "gen"), join(base, "build"))
    fun under(p: String, d: String): Boolean = p == d || p.startsWith(d + "/")
    val sb = StringBuilder()
    for (target in localReplaceTargets(moduleDir)) {
        sb.append("replace $target\n")
        val dir = resolveClean(base, target)
        if (!exists(dir)) {
            sb.append("missing\n")
            continue
        }
        val files = regularFilesBelow(dir) { d -> d.substringAfterLast("/") == ".git" || skipped.any { under(d, it) } }
            .filter { p -> p.split("/").none { it == ".git" } && skipped.none { under(p, it) } }
            .map { relSlash(dir, it) }.sorted()
        for (rel in files) sb.append("$rel ${fileSha(if (rel.isEmpty()) dir else join(dir, rel))}\n")
    }
    return sha256Text(sb.toString())
}

// ---- the project, as ProjectLayout and Dependencies load it

/** A `path:` library of the project (`Library` of cli/.../Dependencies.kt). */
class NativeLibrary(val name: String, val module: String, val dir: String, val sourceDir: String, val sources: List<String>)

/** What the digest reads of a project (`ProjectLayout`): the root, its settings, its own sources (with the tests when they are built) and its libraries. */
class NativeLayout(val root: String, val config: GoktYaml, val appSources: List<String>, val libraries: List<NativeLibrary>)

/** The directory with a `go.mod`, [start] or its nearest parent (`ProjectLayout.findRoot`); a `gokt.yaml` without a `go.mod` on the way is the JVM's error. */
fun digestRoot(start: String): String {
    var d = clean(start)
    while (true) {
        if (isRegularFile(join(d, "go.mod"))) return d
        if (isRegularFile(join(d, GoktYaml.FILE))) doubt("a gokt.yaml without go.mod")
        val up = parentOf(d)
        if (up == d) doubt("no go.mod")
        d = up
    }
}

/** The `module` line of a `go.mod` as `Dependencies.moduleOf`. */
private fun moduleOf(goMod: String): String? {
    for (raw in goMod.lines()) {
        val line = raw.substringBefore("//").trim()
        if (line.startsWith("module ")) return line.removePrefix("module ").trim().trimStart('"').trimEnd('"')
    }
    return null
}

fun loadNativeLayout(start: String, tests: Boolean): NativeLayout {
    val root = digestRoot(start)
    var module: String? = null
    for (raw in readText(join(root, "go.mod")).lines()) {
        val line = raw.trim()
        if (line.startsWith("module ")) {
            module = line.removePrefix("module ").trim().trimStart('"').trimEnd('"')
            break
        }
    }
    if (module == null) doubt("go.mod has no module line")
    val config = GoktYaml.load(root)
    val srcDir = join(root, config.source)
    if (!isDirectory(srcDir)) doubt("no source directory")
    val mainSources = kotlinFilesBelow(srcDir)
    if (mainSources.isEmpty()) doubt("no Kotlin sources")
    val testDir = join(root, config.testSource)
    val testSources = if (tests && isDirectory(testDir)) kotlinFilesBelow(testDir) else emptyList()
    val libraries = pathLibraries(root, config)
    val own = mainSources + testSources
    val libraryFiles = libraries.flatMap { it.sources }.toSet()
    val app = if (libraryFiles.isEmpty()) own else own.filter { it !in libraryFiles }
    return NativeLayout(root, config, app, libraries)
}

/** The libraries of `dependencies:` (`Dependencies.resolve`) when all are `path:` ones and they require no module; a `module:` one is resolved by the JVM. */
private fun pathLibraries(root: String, config: GoktYaml): List<NativeLibrary> {
    val out = ArrayList<NativeLibrary>()
    for (d in config.dependencies) {
        val path = d.path ?: doubt("a module: dependency")
        val name = d.toString()
        val dir = resolveClean(root, path)
        if (!isDirectory(dir)) doubt("$name is not a directory")
        val goMod = join(dir, "go.mod")
        if (!isRegularFile(goMod)) doubt("$name has no go.mod")
        val module = moduleOf(readText(goMod)) ?: doubt("$name has no module line")
        val libConfig = GoktYaml.load(dir)
        if (libConfig.dependencies.isNotEmpty()) doubt("$name has dependencies of its own")
        val sourceDir = join(dir, libConfig.source)
        if (!isDirectory(sourceDir)) doubt("$name has no source directory")
        val sources = kotlinFilesBelow(sourceDir)
        if (sources.isEmpty()) doubt("$name has no Kotlin sources")
        if (out.any { it.module == module }) doubt("two path: dependencies are the module $module")
        out.add(NativeLibrary(name, module, dir, sourceDir, sources))
    }
    return out
}

/** `BuildDigest.dependencyLine` of a `path:` library: its name, `go.mod`, `gokt.yaml`, resources and every source. */
private fun dependencyLine(lib: NativeLibrary): String {
    val files = lib.sources.joinToString(",") { "${relSlash(lib.sourceDir, it)}:${fileSha(it)}" }
    return "${lib.name} go.mod=${hashOrAbsent(join(lib.dir, "go.mod"))} gokt.yaml=${hashOrAbsent(join(lib.dir, GoktYaml.FILE))} resources=${treeDigest(join(lib.dir, GoktYaml.RESOURCES))} $files"
}

// ---- the toolchain and Go

/**
 * The classpath the JVM compiler of [version] would run with, without fetching anything (`ensureCompiler` of Toolchain.kt): the jars of `GOKT_JVM_HOME/lib`, else the cached
 * jars of the version; null when they are not there yet (the JVM path fetches them).
 */
fun cachedClasspath(s: Settings, version: String): String? {
    val jvmHome = s.jvmHome
    if (jvmHome != null) {
        val lib = join(jvmHome, "lib")
        val jars = listNames(lib).filter { it.endsWith(".jar") }
        if (jars.isEmpty()) return null
        return jars.map { join(lib, it) }.joinToString(pathListSeparator())
    }
    if (!compilerCached(s, version)) return null
    val dir = jarsDir(s, version)
    return readText(join(dir, "classpath.txt")).lines().filter { it.isNotEmpty() }.map { join(dir, it) }.joinToString(pathListSeparator())
}

/**
 * `BuildDigest.toolchainFingerprint`: `<gokt version> <Kotlin version>`, then name, size and modification time (ms) of every jar of [classPath], sorted. The versions are the
 * ones this `gokt` expects of the jars ([versions]); jars of another version name other versions, so their digest never matches and the JVM decides.
 */
fun toolchainFingerprint(versions: String, classPath: String): String {
    val entries = ArrayList<String>()
    for (p in classPath.split(pathListSeparator())) {
        if (p.isBlank()) continue
        val info = statResult(p).getOrNull() ?: continue
        if (info.isDir()) doubt("a class directory on the classpath")
        if (!info.mode().isRegular()) continue
        val name = info.name()
        checkName(name)
        entries.add("$name ${info.size()} ${info.modTime().unixMilli()}")
    }
    return "$versions\n" + entries.sorted().joinToString("\n")
}

/** `go env GOVERSION` of the `go` on PATH (`BindingCache.goToolchainVersion`); null when it cannot be run or fails. */
fun goToolchainVersion(): String? {
    val cmd = command("go", "env", "GOVERSION")
    val out = Buffer()
    cmd.stdout = out
    cmd.stderr = out
    try {
        cmd.run()
    } catch (e: GoError) {
        return null
    }
    return out.string().trim()
}

// ---- the digest

/** `Gokt.resolveBindTransitive`: the flag, `GOKT_BIND_TRANSITIVE` (0 or 1), `bind.transitive` of `gokt.yaml`, on. */
fun resolveTransitive(flag: Boolean?, config: GoktYaml, env: (String) -> String): Boolean {
    if (flag != null) return flag
    val v = env("GOKT_BIND_TRANSITIVE")
    if (v == "0") return false
    if (v == "1") return true
    return config.bindTransitive ?: true
}

/** `Gokt.resolveTags`: the flag, `GOKT_TAGS`, `build.tags` of `gokt.yaml`; distinct and sorted. */
fun resolveTagList(flag: List<String>?, config: GoktYaml, env: (String) -> String): List<String> {
    val variable = env("GOKT_TAGS")
    val tags = flag ?: (if (variable.isNotBlank()) parseTagList(variable) ?: doubt("GOKT_TAGS") else null) ?: config.buildTags
    return tags.distinct().sorted()
}

/**
 * The parts of `BuildDigest.compute`, in its order and with its definition: format, toolchain, go, flags, env, sources, dependencies, resources, go.mod, go.sum, gokt.yaml,
 * replaces. A change here is a change of the JVM's `BuildDigest` first (and of its FORMAT); NativeDigestTest fails when the two differ.
 */
fun digestParts(
    layout: NativeLayout, debug: Boolean, transitive: Boolean, tests: Boolean, exportCheck: Boolean, tags: List<String>,
    toolchain: String, goVersion: String, env: (String) -> String,
): List<Pair<String, String>> {
    val root = layout.root
    val sources = layout.appSources.joinToString("\n") { "${relSlash(root, it)} ${fileSha(it)}" }
    return listOf(
        Pair("format", BUILD_DIGEST_FORMAT.toString()),
        Pair("toolchain", sha256Text(toolchain)),
        Pair("go", sha256Text(goVersion)),
        Pair("flags", "debug=$debug transitive=$transitive tests=$tests export=$exportCheck tags=${tags.joinToString(",")}"),
        Pair("env", sha256Text(DIGEST_ENV_KEYS.joinToString("\n") { "$it=${env(it)}" })),
        Pair("sources", sha256Text(sources)),
        Pair("dependencies", sha256Text(layout.libraries.joinToString("\n") { dependencyLine(it) })),
        Pair("resources", treeDigest(join(root, GoktYaml.RESOURCES))),
        Pair("go.mod", hashOrAbsent(join(root, "go.mod"))),
        Pair("go.sum", hashOrAbsent(join(root, "go.sum"))),
        Pair("gokt.yaml", hashOrAbsent(join(root, GoktYaml.FILE))),
        Pair("replaces", localReplacesDigest(root)),
    )
}

/** `BuildDigest.value`: one sha256 over the `key=value` lines of [parts]. */
fun digestValue(parts: List<Pair<String, String>>): String = sha256Text(parts.joinToString("\n") { "${it.first}=${it.second}" })

/** The digest of a build of the project around [cwd] with [flags]: its root and its parts. */
class NativeDigest(val root: String, val parts: List<Pair<String, String>>) {
    val value: String get() = digestValue(parts)
}

/** The working directory as the JVM sees it (`user.dir` is the physical path, symbolic links resolved). */
fun physicalCwd(): String {
    val wd = getwd()
    return evalSymlinksResult(wd).getOrNull() ?: doubt("cannot resolve $wd")
}

fun computeNativeDigest(s: Settings, version: String, flags: BuildFlags, cwd: String): NativeDigest {
    if (go.runtime.GOOS == "windows") doubt("Windows paths compare and print differently")
    val layout = loadNativeLayout(cwd, flags.tests)
    val env = { k: String -> getenv(k) }
    val transitive = resolveTransitive(flags.bindTransitive, layout.config, env)
    val tags = resolveTagList(flags.tags, layout.config, env)
    val classpath = cachedClasspath(s, version) ?: doubt("the compiler of $version is not cached")
    val toolchain = toolchainFingerprint("$version $KOTLIN_VERSION", classpath)
    val goVersion = goToolchainVersion() ?: doubt("go env GOVERSION failed")
    return NativeDigest(layout.root, digestParts(layout, flags.debug, transitive, flags.tests, flags.exportCheck, tags, toolchain, goVersion, env))
}

/** The `key value` lines of `build/gokt/last-build` (`BuildDigest.read`, a later line wins); null when there is no such file. */
fun lastBuild(root: String): List<Pair<String, String>>? {
    val file = join(root, "build", "gokt", "last-build")
    if (!isRegularFile(file)) return null
    val out = ArrayList<Pair<String, String>>()
    for (line in readText(file).lines()) {
        val sp = line.indexOf(' ')
        if (sp < 0) continue
        out.add(Pair(line.substring(0, sp), line.substring(sp + 1)))
    }
    return out
}

private fun recorded(record: List<Pair<String, String>>, key: String): String? = record.lastOrNull { it.first == key }?.second

// ---- go.work (Gokt.goWorkHint, P-239)

/** The directories of the `use` directives of a `go.work` (`Gokt.goWorkUses`). */
fun goWorkUseDirs(text: String): List<String> {
    val out = ArrayList<String>()
    var block = false
    for (raw in text.lines()) {
        val line = raw.substringBefore("//").trim()
        if (line.isEmpty()) continue
        if (block && line == ")") block = false
        else if (block) out.add(line.trimStart('"', '`').trimEnd('"', '`'))
        else if (line == "use (" || line == "use(") block = true
        else if (line.startsWith("use ") || line.startsWith("use\t")) out.add(line.removePrefix("use").trim().trimStart('"', '`').trimEnd('"', '`'))
    }
    return out
}

private fun sameDirectory(a: String, b: String): Boolean {
    if (a == b) return true
    val x = statResult(a).getOrNull() ?: return false
    val y = statResult(b).getOrNull() ?: return false
    return sameFile(x, y)
}

/** `Gokt.goWorkHint`: the warning for a `go.work` that Go uses in [project] and that does not `use` it, or null. */
fun goWorkHint(project: String, gowork: String): String? {
    if (gowork == "off") return null
    var work: String? = null
    if (gowork.isNotEmpty() && gowork != "auto") {
        if (clean(gowork) != gowork) doubt("GOWORK is not a clean path")
        if (isAbs(gowork) && isRegularFile(gowork)) work = gowork
    } else {
        var d = project
        while (true) {
            val f = join(d, "go.work")
            if (isRegularFile(f)) {
                work = f
                break
            }
            val up = parentOf(d)
            if (up == d) break
            d = up
        }
    }
    if (work == null) return null
    val text = try {
        readText(work)
    } catch (e: GoError) {
        return null
    }
    val dir = parentOf(clean(work))
    if (goWorkUseDirs(text).any { sameDirectory(resolveClean(dir, it), project) }) return null
    val rel = relSlash(dir, project).let { if (it == ".") "" else it }
    val use = if (rel.isEmpty()) "." else if (rel == ".." || rel.startsWith("../")) rel else "./$rel"
    return "warning: $work does not use this project, so go build, go vet and gopls in $project stop with \"main module ... does not contain package\"; " +
        "add the line `use $use` to it (gokt builds with GOWORK=off and does not need it)"
}

// ---- the commands

/**
 * `gokt build` with nothing to do (P-251): the exit code 0 after the JVM's lines (`gokt: project <root>` when the project is not the working directory or under
 * `--verbose`, the go.work warning, the up-to-date line), or null when the JVM compiler is to run: an input changed, `--no-cache`, `--debug` (it compiles a debug binary even
 * after a skipped build), or any doubt. Nothing is printed before the decision is made.
 */
fun noopBuild(s: Settings, version: String, args: List<String>): Int? {
    try {
        val flags = parseBuildFlags(args) ?: return null
        if (flags.noCache || flags.debug) return null
        val cwd = physicalCwd()
        val digest = computeNativeDigest(s, version, flags, cwd)
        val record = lastBuild(digest.root) ?: return null
        if (recorded(record, "inputs") != digest.value) return null
        if (recorded(record, "gen") != treeDigest(join(digest.root, "gen"))) return null
        val lines = ArrayList<String>()
        if (digest.root != clean(cwd) || verboseOutput()) lines.add("project ${digest.root}")
        val hint = goWorkHint(digest.root, getenv("GOWORK"))
        if (hint != null) lines.add(hint)
        lines.add(UP_TO_DATE)
        for (l in lines) note(l)
        return 0
    } catch (e: Exception) {
        return null
    }
}

/**
 * The hidden `gokt build-digest [build options]` (P-251, for NativeDigestTest): the parts of the digest the native `gokt` computes for a build in the working directory,
 * `key=value` per line, then `inputs=<digest>` and `gen=<digest of gen/>`. `--debug` and `--no-cache` are accepted (they are part of the digest or not of it); a doubt is
 * `delegate: <reason>` on stderr and exit 3.
 */
fun buildDigestCommand(s: Settings, version: String, args: List<String>): Int {
    try {
        val flags = parseBuildFlags(args) ?: doubt("options the launcher does not decide: ${args.joinToString(" ")}")
        val digest = computeNativeDigest(s, version, flags, physicalCwd())
        for (p in digest.parts) println("${p.first}=${p.second}")
        println("inputs=${digest.value}")
        println("gen=${treeDigest(join(digest.root, "gen"))}")
        return 0
    } catch (e: Exception) {
        eprintln("delegate: ${e.message}")
        return 3
    }
}
