import go.bytes.Buffer
import go.os.environ
import go.os.exec.command
import go.os.getenv
import go.os.remove
import go.path.filepath.clean
import go.path.filepath.join
import go.regexp.mustCompile

/**
 * P-252a: the project resolution of a build, once, here in the native `gokt` (ADR-0033 amendment "P-252"): the project root (`go.mod`, stopped by a `gokt.yaml`), its module path,
 * `gokt.yaml`, the Kotlin sources and tests, and the gokotlin libraries of `dependencies:` (P-145, ADR-0045: `path:` ones, and `module:` ones fetched with `go mod download -json`
 * and selected with Go's minimal version selection). The JVM compiler gets the result in a compile request and only compiles; its own copy (cli/.../ProjectLayout.kt
 * `load`, cli/.../Dependencies.kt `resolve`) serves the callers that still send it a command line until P-252c, with the same messages.
 *
 * Every problem is a [GoktException] with the JVM's message (`gokt: <message>`, exit 1).
 */

/** One `require` line of a `go.mod`: module path, version, `// indirect`. */
class GoRequire(val module: String, val version: String, val indirect: Boolean)

/** A gokotlin library of the dependency graph (`Library` of cli/.../Dependencies.kt). [name] is `path: ../lib` or `github.com/x/y@v1.2.3`. */
class ResolvedLibrary(
    val name: String,
    val module: String,
    /** The resolved version of a `module:` dependency, null for a `path:` one. */
    val version: String?,
    /** The directory of the library project; for a `module:` dependency a directory of the Go module cache. */
    val dir: String,
    /** `source` of its `gokt.yaml` below [dir]. */
    val sourceDir: String,
    /** Its `.kt` files below [sourceDir], sorted; in a test build of the project a `path:` library's [fixtureSources] follow them (P-307). */
    val sources: List<String>,
    val requires: List<GoRequire>,
    /** `bind.nonNull` of its `gokt.yaml` (P-160). */
    val bindNonNull: List<String>,
    /** P-307 (ADR-0052 amendment): the `.kt` files of its `src/testFixtures/kotlin`, already part of [sources]; only a `path:` library of a test build has them, sorted. */
    val fixtureSources: List<String> = emptyList(),
) {
    val isPath: Boolean get() = version == null

    /** Its `src/main/resources` (P-175). */
    val resourcesDir: String get() = join(dir, GoktYaml.RESOURCES)
}

/** A project as a build sees it before the compile: what `ProjectLayout.load` reads of the tree, without the parse of the sources (the JVM's part, ADR finding 5). */
class ResolvedProject(
    val root: String,
    val module: String,
    val config: GoktYaml,
    /** The `.kt` files of `source`, sorted. */
    val mainSources: List<String>,
    /** The `.kt` files of `test` when the build compiles the tests, sorted; else empty. */
    val testSources: List<String>,
    val libraries: List<ResolvedLibrary>,
    /** The `.kt` files of `test` that this build does not compile (P-173: their `go.*` imports are bound for the IDE), sorted. */
    val uncompiledTests: List<String>,
    /** The `.kt` files of `src/testFixtures/kotlin` when the build compiles the tests (P-296, ADR-0052), sorted; else empty (they are then part of [uncompiledTests]). */
    val fixtureSources: List<String> = emptyList(),
) {
    /** The fixtures the compile request lists: the project's own and those of its `path:` libraries (P-307). */
    val allFixtureSources: List<String> get() = fixtureSources + libraries.flatMap { it.fixtureSources }

    /** The files of the project itself, with its tests, without the libraries' (`ProjectLayout.appSources`). */
    val appSources: List<String> get() {
        val own = mainSources + fixtureSources + testSources
        val libraryFiles = libraries.flatMap { it.sources }.toSet()
        return if (libraryFiles.isEmpty()) own else own.filter { it !in libraryFiles }
    }

    /** `bind.nonNull` of the project and its libraries, distinct and sorted (`ProjectLayout.bindNonNull`). */
    val bindNonNull: List<String> get() = (config.bindNonNull + libraries.flatMap { it.bindNonNull }).distinct().sorted()

    val work: String get() = join(root, "build", "gokt")
    val gen: String get() = join(root, "gen")
}

/**
 * The directory with a `go.mod`, [start] or its nearest parent (`ProjectLayout.findRoot`). The search stops at the first directory with a `gokt.yaml` (P-178): without a `go.mod`
 * there it is an error ([noGoModMessage]).
 */
fun findBuildRoot(start: String): String {
    var d = clean(start)
    while (true) {
        if (isRegularFile(join(d, "go.mod"))) return d
        if (isRegularFile(join(d, GoktYaml.FILE))) throw GoktException(noGoModMessage(d))
        val up = parentOf(d)
        if (up == d) break
        d = up
    }
    throw GoktException("no go.mod found in $start or any parent directory: run gokt inside a Go module (go mod init <module>)")
}

/** `gokt.yaml` of [dir]; a problem is the JVM's message, prefixed with [prefix] for a library. */
private fun loadYaml(dir: String, prefix: String): GoktYaml {
    try {
        return GoktYaml.load(dir)
    } catch (e: GoktYamlException) {
        throw GoktException(prefix + (e.message ?: "gokt.yaml cannot be read"))
    }
}

/** The `.kt` files below [dir], sorted; an unreadable directory is a problem of the project. */
fun kotlinFiles(dir: String): List<String> {
    try {
        return kotlinFilesBelow(dir)
    } catch (e: NoNativeDecision) {
        throw GoktException(e.message ?: "cannot read $dir")
    }
}

/**
 * The project that contains [start] (`ProjectLayout.load` up to the parse): with [tests] the Kotlin tests are compiled too. [fetch] gives the directory of a `module:` dependency
 * (`go mod download -json`, [goModDownloadDir]).
 */
fun resolveProject(start: String, tests: Boolean, fetch: (String, String, String) -> String): ResolvedProject {
    val root = findBuildRoot(start)
    var module: String? = null
    for (raw in readText(join(root, "go.mod")).lines()) {
        val line = raw.trim()
        if (line.startsWith("module ")) {
            module = line.removePrefix("module ").trim().trimStart('"').trimEnd('"')
            break
        }
    }
    if (module == null) throw GoktException("${join(root, "go.mod")} has no module line")
    val config = loadYaml(root, "")
    val srcDir = join(root, config.source)
    if (!isDirectory(srcDir)) throw GoktException("no Kotlin sources: $srcDir does not exist" + if (config.source != GoktYaml.DEFAULT_SOURCE) " (source in gokt.yaml)" else "")
    val mainSources = kotlinFiles(srcDir)
    if (mainSources.isEmpty()) throw GoktException("no .kt files below $srcDir")
    val testDir = join(root, config.testSource)
    val testSources = if (tests && isDirectory(testDir)) kotlinFiles(testDir) else emptyList()
    val libraries = resolveDependencies(root, config, fetch).let { all -> if (tests) all.map { withFixtures(it, config) } else all }
    val fixtureDir = join(root, GoktYaml.TEST_FIXTURES)
    val fixtureSources = if (tests && isDirectory(fixtureDir)) kotlinFiles(fixtureDir) else emptyList()
    val compiled = (mainSources + fixtureSources + testSources + libraries.flatMap { it.sources }).toSet()
    // the tests and fixtures that this build does not compile: their `go.*` imports are bound for the IDE
    val uncompiled = if (tests) emptyList() else {
        val all = ArrayList<String>()
        if (isDirectory(fixtureDir)) all.addAll(kotlinFiles(fixtureDir))
        if (isDirectory(testDir)) all.addAll(kotlinFiles(testDir))
        all.filter { it !in compiled }.sorted()
    }
    return ResolvedProject(root, module, config, mainSources, testSources, libraries, uncompiled, fixtureSources)
}

/**
 * P-307 (ADR-0052 amendment, owner option A): in a test build the `src/testFixtures/kotlin` of a `path:` dependency of [config] is compiled with it, as Gradle's
 * `testFixtures(project(..))`. A `module:` dependency has none (a module ships without fixtures) and a library that is only required by another one is not asked.
 */
private fun withFixtures(lib: ResolvedLibrary, config: GoktYaml): ResolvedLibrary {
    if (!lib.isPath || config.dependencies.none { it.path != null && it.toString() == lib.name }) return lib
    val dir = join(lib.dir, GoktYaml.TEST_FIXTURES)
    if (!isDirectory(dir)) return lib
    val fixtures = kotlinFiles(dir).filter { it !in lib.sources }
    if (fixtures.isEmpty()) return lib
    return ResolvedLibrary(lib.name, lib.module, lib.version, lib.dir, lib.sourceDir, lib.sources + fixtures, lib.requires, lib.bindNonNull, fixtures)
}

// ---- the dependency graph (Dependencies.resolve)

/** A `module:` requirement on the work list: module, version, who asked (`gokt.yaml:3` or a library's name). */
private class PendingModule(val module: String, val version: String, val by: String)

/** The libraries of [root]: `path:` ones in the order of `gokt.yaml`, then the `module:` ones sorted by module path, each at the highest version the graph requires. */
fun resolveDependencies(root: String, config: GoktYaml, fetch: (String, String, String) -> String): List<ResolvedLibrary> {
    if (config.dependencies.isEmpty()) return emptyList()
    val paths = ArrayList<ResolvedLibrary>()
    val pathModules = HashMap<String, ResolvedLibrary>() // lookups only
    val queue = ArrayList<PendingModule>()
    for (d in config.dependencies) {
        val path = d.path
        if (path != null) {
            val lib = loadPathLibrary(root, d, path)
            val other = pathModules[lib.module]
            if (other != null) throw GoktException("gokt.yaml:${d.line}: ${lib.name} and ${other.name} are the same Go module ${lib.module}")
            pathModules[lib.module] = lib
            paths.add(lib)
        } else {
            queue.add(PendingModule(d.module!!, d.version!!, "gokt.yaml:${d.line}"))
        }
    }
    for (lib in paths) queue.addAll(libraryRequirements(lib))
    val loaded = HashMap<String, ResolvedLibrary>() // "module@version" -> library; lookups only
    val selected = HashMap<String, String>() // module -> version; read in sorted order below
    var next = 0
    while (next < queue.size) {
        val w = queue[next++]
        if (pathModules.containsKey(w.module)) continue // a path dependency stands in for the module, as a Go replace does
        val key = "${w.module}@${w.version}"
        if (!loaded.containsKey(key)) {
            val lib = loadModuleLibrary(w, fetch)
            loaded[key] = lib
            queue.addAll(libraryRequirements(lib))
        }
        val had = selected[w.module]
        if (had == null || compareGoVersions(w.version, had) > 0) selected[w.module] = w.version
    }
    return paths + selected.keys.sorted().map { m -> loaded["$m@${selected[m]}"]!! }
}

/** The `module:` entries of [lib]'s `gokt.yaml`; a `path:` entry there is an error (ADR-0045 #3). */
private fun libraryRequirements(lib: ResolvedLibrary): List<PendingModule> {
    val config = loadYaml(lib.dir, "${lib.name}: ")
    val out = ArrayList<PendingModule>()
    for (d in config.dependencies) {
        if (d.path != null) {
            throw GoktException(
                "${lib.name}: gokt.yaml:${d.line}: 'path: ${d.path}' is not allowed in a dependency: path: entries are only honoured in the project that is built, like a Go replace. " +
                    "List the directory under dependencies: in the gokt.yaml of that project, or let the library require a module: version",
            )
        }
        out.add(PendingModule(d.module!!, d.version!!, lib.name))
    }
    return out
}

private fun loadPathLibrary(root: String, d: GoktDependency, path: String): ResolvedLibrary {
    val name = d.toString()
    val dir = clean(join(root, path))
    if (!isDirectory(dir)) throw GoktException("gokt.yaml:${d.line}: $name: $dir is not a directory")
    return loadLibrary(dir, name, null, "gokt.yaml:${d.line}: ")
}

private fun loadModuleLibrary(w: PendingModule, fetch: (String, String, String) -> String): ResolvedLibrary {
    val dir = fetch(w.module, w.version, w.by)
    val lib = loadLibrary(clean(absolute(dir)), "${w.module}@${w.version}", w.version, "")
    if (lib.module != w.module) throw GoktException("${w.module}@${w.version} declares the module path ${lib.module} in its go.mod (required by ${w.by})")
    return lib
}

private fun loadLibrary(dir: String, name: String, version: String?, where: String): ResolvedLibrary {
    val goMod = join(dir, "go.mod")
    if (!isRegularFile(goMod)) throw GoktException("$where$name: $dir has no go.mod: a gokotlin library is a Go module (a gokotlin project)")
    val text = readText(goMod)
    val module = goModModule(text) ?: throw GoktException("$where$name: $goMod has no module line")
    val config = loadYaml(dir, "$name: ")
    val sourceDir = join(dir, config.source)
    if (!isDirectory(sourceDir)) throw GoktException("$where$name: no Kotlin sources: $sourceDir does not exist (source in its gokt.yaml is ${config.source})")
    val sources = kotlinFiles(sourceDir)
    if (sources.isEmpty()) throw GoktException("$where$name: no .kt files below $sourceDir")
    return ResolvedLibrary(name, module, version, dir, sourceDir, sources, goModRequirements(text), config.bindNonNull)
}

// ---- go.mod (Dependencies.moduleOf, requirements, compareVersions)

/** The `module` line of a `go.mod` (comments removed). */
fun goModModule(goMod: String): String? {
    for (raw in goMod.lines()) {
        val line = raw.substringBefore("//").trim()
        if (line.startsWith("module ")) return line.removePrefix("module ").trim().trimStart('"').trimEnd('"')
    }
    return null
}

/** [s] split at runs of ASCII white space (`split(Regex("\\s+"))` of a trimmed line). */
fun whiteFields(s: String): List<String> {
    val out = ArrayList<String>()
    val field = StringBuilder()
    for (c in s) {
        if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C') {
            if (field.isNotEmpty()) {
                out.add(field.toString())
                field.clear()
            }
        } else {
            field.append(c)
        }
    }
    if (field.isNotEmpty()) out.add(field.toString())
    if (out.isEmpty()) out.add("")
    return out
}

/** The `require` entries of a `go.mod`: single lines and blocks. */
fun goModRequirements(goMod: String): List<GoRequire> {
    val out = ArrayList<GoRequire>()
    var block = false
    for (raw in goMod.lines()) {
        val comment = raw.indexOf("//")
        val indirect = comment >= 0 && raw.substring(comment + 2).trim().startsWith("indirect")
        val line = raw.substringBefore("//").trim()
        if (line.isEmpty()) continue
        if (block) {
            if (line == ")") {
                block = false
                continue
            }
            val f = whiteFields(line)
            if (f.size >= 2) out.add(GoRequire(f[0], f[1], indirect))
            continue
        }
        val w = whiteFields(line)
        if (w[0] == "require" && w.size == 2 && w[1] == "(") block = true
        else if (w[0] == "require" && w.size >= 3) out.add(GoRequire(w[1], w[2], indirect))
    }
    return out
}

private fun versionNumber(s: String): Long = s.toLongOrNull() ?: 0L

/** Go's version order (semver, `v` prefix): numbers first, a pre-release is lower than the release, build metadata is ignored. Negative when [a] is lower than [b]. */
fun compareGoVersions(a: String, b: String): Int {
    val ca = a.removePrefix("v").substringBefore("+")
    val cb = b.removePrefix("v").substringBefore("+")
    val na = ca.substringBefore("-").split(".").map { versionNumber(it) }
    val nb = cb.substringBefore("-").split(".").map { versionNumber(it) }
    val pa = if (ca.contains("-")) ca.substringAfter("-").split(".") else emptyList()
    val pb = if (cb.contains("-")) cb.substringAfter("-").split(".") else emptyList()
    val n = if (na.size > nb.size) na.size else nb.size
    for (i in 0 until n) {
        val x = if (i < na.size) na[i] else 0L
        val y = if (i < nb.size) nb[i] else 0L
        if (x != y) return if (x < y) -1 else 1
    }
    if (pa.isEmpty() || pb.isEmpty()) return if (pa.isEmpty() && pb.isEmpty()) 0 else if (pa.isEmpty()) 1 else -1
    val m = if (pa.size < pb.size) pa.size else pb.size
    for (i in 0 until m) {
        val x = pa[i]
        val y = pb[i]
        val xn = x.toLongOrNull()
        val yn = y.toLongOrNull()
        val c = if (xn != null && yn != null) (if (xn < yn) -1 else if (xn > yn) 1 else 0)
            else if (xn != null) -1
            else if (yn != null) 1
            else x.compareTo(y)
        if (c != 0) return c
    }
    return if (pa.size < pb.size) -1 else if (pa.size > pb.size) 1 else 0
}

// ---- go commands

/** The exit code (127: `go` cannot be started) and the standard output followed by the standard error of [args] run in [dir] (`GoModDownload.run`): `GOWORK=off`, `GOFLAGS=-mod=mod` unless set; with [modFile] (P-682) the command uses that copy of `go.mod`. */
fun runGo(dir: String, args: List<String>, modFile: String? = null): Pair<Int, String> {
    val cmd = command("go", *args.toTypedArray())
    cmd.dir = dir
    cmd.env = (environ() + goToolEnv(true) + (if (modFile == null) emptyList() else listOf("GOFLAGS=" + modFileGoFlags(getenv("GOFLAGS"), modFile)))).toMutableList()
    val out = Buffer()
    val err = Buffer()
    cmd.stdout = out
    cmd.stderr = err
    var code = 0
    try {
        cmd.run()
    } catch (e: GoError) {
        val state = cmd.processState
        if (state == null) return Pair(127, "cannot run go: ${e.message}. Is Go installed and on PATH?")
        code = state.exitCode()
    }
    return Pair(code, out.string() + err.string())
}

/** The environment of the go commands of a build: `GOWORK=off` ([forceWorkOff], else only when unset), `GOFLAGS=-mod=mod` when unset. */
fun goToolEnv(forceWorkOff: Boolean): List<String> {
    val out = ArrayList<String>()
    if (forceWorkOff || getenv("GOWORK").isEmpty()) out.add("GOWORK=off")
    if (getenv("GOFLAGS").isEmpty()) out.add("GOFLAGS=-mod=mod")
    return out
}

private val jsonDir = mustCompile(""""Dir":\s*"((?:[^"\\]|\\.)*)"""")
private val jsonError = mustCompile(""""Error":\s*"((?:[^"\\]|\\.)*)"""")

private fun isNetworkProblem(s: String): Boolean =
    listOf("dial tcp", "no such host", "i/o timeout", "connection refused", "Temporary failure in name resolution", "network is unreachable").any { s.contains(it) }

/** The text of a JSON string body as `go mod download -json` writes it. */
private fun jsonText(body: String): String = try {
    JsonParser("\"" + body + "\"").str()
} catch (e: JsonException) {
    body
}

/**
 * The directory of [module] at [version] in the Go module cache (`GoModDownload.fetch`): `go mod download -json <module>@<version>` in [root], so that `GOPROXY`, `GOFLAGS`,
 * `GONOSUMDB`, `GOMODCACHE` and the checksum database of the user apply. [by] names who required it; [modFile] as for [runGo].
 */
fun goModDownloadDir(root: String, module: String, version: String, by: String, modFile: String? = null): String {
    val r = runGo(root, listOf("mod", "download", "-json", "$module@$version"), modFile)
    val out = r.second
    val dirMatch = jsonDir.findStringSubmatch(out)
    val errorMatch = jsonError.findStringSubmatch(out)
    val dir = if (dirMatch.size >= 2) jsonText(dirMatch[1]) else ""
    val error = if (errorMatch.size >= 2) jsonText(errorMatch[1]) else null
    if (r.first != 0 || error != null || dir.isEmpty()) {
        val why = error ?: out.trim().ifEmpty { "go mod download exited with ${r.first}" }
        throw GoktException(
            "cannot fetch the dependency $module@$version: $why" +
                (if (isNetworkProblem(why)) "\n  (the Go proxy cannot be reached: the module must be in the Go module cache, or set GOPROXY / GOFLAGS=-mod=mod)" else "") +
                " (required by $by)",
        )
    }
    return dir
}

// ---- the Go module of the project (Dependencies.syncGoMod, completeSums, completeGoMod, writeSourceRoots)


/** A requirement the libraries put on the project: the highest version that one lists, indirect when every library that lists it marks it `// indirect`. */
class WantedModule(val module: String, val version: String, val indirect: Boolean)

private val replacedModule = mustCompile("""(?m)^\s*(?:replace\s+)?(\S+)(?:\s+\S+)?\s*=>""")

/** The requirements of [libraries] that the project's `go.mod` ([goMod], its text) must hold, by module path: not `rt`, not a library of the graph, not a module the project replaces. */
fun wantedModules(goMod: String, libraries: List<ResolvedLibrary>): List<WantedModule> {
    val replaced = replacedModule.findAllStringSubmatch(goMod, -1).map { it[1] }.toSet()
    val libraryModules = libraries.map { it.module }.toSet()
    val wanted = HashMap<String, WantedModule>() // read in sorted order below
    for (lib in libraries) {
        for (r in lib.requires) {
            if (r.module == RT_MODULE || r.module in libraryModules || r.module in replaced) continue
            val had = wanted[r.module]
            wanted[r.module] = if (had == null) WantedModule(r.module, r.version, r.indirect)
                else WantedModule(r.module, if (compareGoVersions(had.version, r.version) >= 0) had.version else r.version, had.indirect && r.indirect)
        }
    }
    return wanted.keys.sorted().map { wanted[it]!! }
}

/** What [syncGoMod] wrote to `go.mod`: the requirements added or raised (`module@version`, sorted); [indirect] those that every library lists as `// indirect`. */
class GoModSync(val direct: List<String>, val indirect: List<String>) {
    val changed: Boolean get() = direct.isNotEmpty() || indirect.isNotEmpty()
}

/**
 * The `require` lines that the libraries need in the project's `go.mod` (ADR-0045 #5, P-238): a module that every library marks `// indirect` and the project lacks is appended in a
 * block of its own; the others go through one `go mod edit -require=...`. Nothing is written when `go.mod` holds them already.
 * With [modFile] (P-682) that copy is completed instead of the project's `go.mod`.
 */
fun syncGoMod(root: String, libraries: List<ResolvedLibrary>, modFile: String? = null): GoModSync {
    if (libraries.isEmpty()) return GoModSync(emptyList(), emptyList())
    val goMod = modFile ?: join(root, "go.mod")
    val text = readText(goMod)
    val have = HashMap<String, String>() // lookups only
    for (r in goModRequirements(text)) have[r.module] = r.version
    val missing = wantedModules(text, libraries).filter { w ->
        val v = have[w.module]
        v == null || compareGoVersions(v, w.version) < 0
    }
    if (missing.isEmpty()) return GoModSync(emptyList(), emptyList())
    val append = missing.filter { it.indirect && !have.containsKey(it.module) }
    val appended = append.map { it.module }.toSet()
    val edit = missing.filter { it.module !in appended }
    if (edit.isNotEmpty()) {
        val r = runGo(root, listOf("mod", "edit") + edit.map { "-require=${it.module}@${it.version}" }, modFile)
        if (r.first != 0) throw GoktException("cannot add the requirements ${edit.joinToString(", ") { "${it.module}@${it.version}" }} of the dependencies to go.mod: ${r.second.trim()}")
    }
    if (append.isNotEmpty()) {
        // after the go mod edit, so that the direct requirements join the project's and the indirect ones get a block of their own, as Go writes them
        val now = readText(goMod)
        val block = StringBuilder("\nrequire (\n")
        for (w in append) block.append("\t${w.module} ${w.version} // indirect\n")
        block.append(")\n")
        writeText(goMod, (if (now.isEmpty() || now.endsWith("\n")) now else now + "\n") + block.toString())
    }
    return GoModSync(missing.filter { !it.indirect }.map { "${it.module}@${it.version}" }, missing.filter { it.indirect }.map { "${it.module}@${it.version}" })
}

/**
 * Whether [goSum] has, for each of [modules] at the version that [goMod] requires, the checksum of its `go.mod` and one of its code at that version or a higher one
 * (`Dependencies.sumsComplete`). A module that [goMod] does not require counts as missing.
 */
fun sumsComplete(goMod: String, goSum: String, modules: List<String>): Boolean {
    val listed = HashMap<String, String>() // lookups only
    for (r in goModRequirements(goMod)) listed[r.module] = r.version
    val goModSums = HashSet<String>()
    val code = HashMap<String, ArrayList<String>>() // lookups only
    for (line in goSum.lines()) {
        val f = whiteFields(line.trim())
        if (f.size < 3) continue
        if (f[1].endsWith("/go.mod")) {
            goModSums.add(f[0] + " " + f[1].removeSuffix("/go.mod"))
        } else {
            val versions = code[f[0]] ?: ArrayList<String>()
            versions.add(f[1])
            code[f[0]] = versions
        }
    }
    for (m in modules) {
        val v = listed[m] ?: return false
        if (!goModSums.contains("$m $v")) return false
        if ((code[m] ?: ArrayList<String>()).none { compareGoVersions(it, v) >= 0 }) return false
    }
    return true
}

/**
 * P-238 (GK-080): the checksums of the libraries' Go modules before any of their packages is named or bound: `go mod download <module>...` when [force] (`go.mod` was just
 * written) or `go.sum` lacks one ([sumsComplete]). True when it ran; a [GoktException] of one line when that fails.
 * With [modFile] (P-682) that copy and the `go.sum` next to it.
 */
fun completeSums(root: String, libraries: List<ResolvedLibrary>, force: Boolean, modFile: String? = null): Boolean {
    if (libraries.isEmpty()) return false
    val goMod = readText(modFile ?: join(root, "go.mod"))
    val modules = wantedModules(goMod, libraries).map { it.module }
    if (modules.isEmpty()) return false
    val sumFile = join(if (modFile == null) root else parentOf(modFile), "go.sum")
    val sum = if (isRegularFile(sumFile)) readText(sumFile) else ""
    if (!force && sumsComplete(goMod, sum, modules)) return false
    val r = runGo(root, listOf("mod", "download") + modules, modFile)
    if (r.first != 0) {
        val lines = r.second.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val first = if (lines.isEmpty()) "go mod download exited with ${r.first}" else lines[0].removePrefix("go: ")
        val more = if (lines.size <= 1) "" else if (lines.size == 2) " (and 1 more error)" else " (and ${lines.size - 1} more errors)"
        throw GoktException(
            "go.mod and go.sum are incomplete for the dependencies: go mod download failed: $first$more; build again when the Go proxy can be reached (offline, the modules must be in the Go module cache)",
        )
    }
    return true
}

/** `a@v1, b@v2 (needed by the dependencies) and 3 modules that they require indirectly`; `3 modules that the dependencies require indirectly` without direct ones (`Gokt.goModChange`). */
fun goModChange(sync: GoModSync): String {
    val n = sync.indirect.size
    val modules = if (n == 1) "1 module" else "$n modules"
    if (sync.direct.isEmpty()) return "$modules that the dependencies require indirectly"
    return sync.direct.joinToString(", ") + " (needed by the dependencies)" + if (n == 0) "" else " and $modules that they require indirectly"
}

/** The text of [file], or null when it cannot be read. */
private fun readOrNull(file: String): String? = try {
    if (isRegularFile(file)) readText(file) else null
} catch (e: GoError) {
    null
}

/**
 * The libraries' modules in `go.mod` and their checksums in `go.sum` before a compile (`Gokt.prepareGoMod`, P-145, P-238): [syncGoMod], then [completeSums], each change said
 * in one line. False when they cannot be completed (the problem is said). With [modFile] (P-682) the copies are completed; what they got is said at the end ([ModuleCopy.lacking]).
 */
fun prepareGoMod(project: ResolvedProject, modFile: String? = null): Boolean {
    if (project.libraries.isEmpty()) return true
    try {
        val sync = syncGoMod(project.root, project.libraries, modFile)
        val goSum = join(project.root, "go.sum")
        val before = readOrNull(goSum)
        val downloaded = completeSums(project.root, project.libraries, sync.changed, modFile)
        if (modFile != null) return true
        // said after the download, so that a failure is the one line of its exception
        if (sync.changed) note("go.mod now requires " + goModChange(sync))
        else if (downloaded && readOrNull(goSum) != before) note("go.sum now lists the checksums of the dependencies' Go modules")
        return true
    } catch (e: GoktException) {
        note(e.message ?: "go.mod cannot be completed")
        return false
    } catch (e: GoError) {
        note("cannot complete go.mod for the dependencies: ${e.message}")
        return false
    }
}

/** `-tags=a,b` for `go build` / `go test` / `go list`, nothing without tags. */
fun tagArgs(tags: List<String>): List<String> = if (tags.isEmpty()) emptyList() else listOf("-tags=" + tags.joinToString(","))

/**
 * P-264 (GK-099): true when `go.sum` lacks the module hash (`<module> <version> h1:`, not the `/go.mod` line) of a direct requirement of `go.mod` that is not replaced, so that a
 * plain `go build` would fail with "missing go.sum entry". Reads two small files, starts no process.
 */
fun goSumLacksModules(root: String): Boolean {
    val goMod = join(root, "go.mod")
    if (!isRegularFile(goMod)) return false
    val text = readText(goMod)
    val replaced = HashSet<String>()
    for (raw in text.lines()) {
        val line = raw.substringBefore("//").trim().removePrefix("replace").trim()
        val arrow = line.indexOf("=>")
        if (arrow > 0) replaced.add(whiteFields(line.substring(0, arrow).trim())[0])
    }
    val wanted = goModRequirements(text).filter { !it.indirect && !replaced.contains(it.module) }
    if (wanted.isEmpty()) return false
    val have = HashSet<String>()
    val sum = readOrNull(join(root, "go.sum")) ?: ""
    for (line in sum.lines()) {
        val f = whiteFields(line.trim())
        if (f.size >= 3 && !f[1].endsWith("/go.mod") && f[2].startsWith("h1:")) have.add(f[0] + " " + f[1])
    }
    return wanted.any { !have.contains(it.module + " " + it.version) }
}

/**
 * P-179 (GK-041): after the compile wrote `gen/`, `go.mod` and `go.sum` are completed for its packages (`go list -mod=mod -deps [-test] [-tags=...] ./gen/...`), so that a plain
 * `go build` of `gen/` works. Null when it worked, else the reason for a warning.
 */
fun completeGoMod(root: String, tests: Boolean, tags: List<String>): String? {
    if (!isDirectory(join(root, "gen"))) return null
    val args = listOf("list", "-mod=mod", "-deps", "-f", "{{if false}}{{end}}") + (if (tests) listOf("-test") else emptyList()) + tagArgs(tags) + listOf("./gen/...")
    val r = runGo(root, args)
    if (r.first == 0) return null
    val why = r.second.lines().filter { it.isNotBlank() }.joinToString("\n  ").ifEmpty { "go list exited with ${r.first}" }
    val offline = getenv("GOPROXY") == "off" || why.contains("GOPROXY=off") || listOf("dial tcp", "no such host", "i/o timeout", "connection refused", "network is unreachable").any { why.contains(it) }
    return "go.mod and go.sum could not be completed for the Go modules of the dependencies, so `go build` will ask for `go mod tidy` (gen/ itself is complete):\n  $why" +
        if (offline) "\n  (offline: the modules must be in the Go module cache; run `go mod tidy` or the build again when the Go proxy can be reached)" else ""
}

/** `build/gokt/dependencies.txt`: the source directories of the libraries, one per line, for the IDE (`Dependencies.writeSourceRoots`); removed without libraries, written only on a change. [into]: another directory (P-682). */
fun writeSourceRoots(project: ResolvedProject, into: String? = null) {
    val file = join(into ?: project.work, "dependencies.txt")
    if (project.libraries.isEmpty()) {
        if (exists(file)) remove(file)
        return
    }
    val text = project.libraries.joinToString("") { it.sourceDir + "\n" }
    if (isRegularFile(file) && readText(file) == text) return
    writeText(file, text)
}

/**
 * The binding cache of the project at [root] (`Gokt.bindCacheDir`, P-183): `build/gokt/cache` below the directory of the nearest `go.work` (at [root] or above) that lists [root]
 * in a `use` directive, so the projects of one workspace bind a Go package once; else the project's own.
 */
fun bindCacheDir(root: String): String {
    val project = clean(root)
    val own = join(project, "build", "gokt", "cache")
    var d = project
    while (true) {
        val work = join(d, "go.work")
        if (isRegularFile(work)) {
            val uses = readOrNull(work)?.let { goWorkUseDirs(it) } ?: emptyList()
            val dir = d
            return if (uses.any { sameDirectory(if (go.path.filepath.isAbs(it)) clean(it) else clean(join(dir, it)), project) }) join(d, "build", "gokt", "cache") else own
        }
        val up = parentOf(d)
        if (up == d) return own
        d = up
    }
}
