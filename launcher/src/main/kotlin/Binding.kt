import go.archive.zip.openReader
import go.bytes.Buffer
import go.io.readAll
import go.os.environ
import go.os.exec.command
import go.os.getenv
import go.os.lookupEnv
import go.os.lstatResult
import go.os.mkdirTemp
import go.os.readDirResult
import go.os.readFile
import go.os.remove
import go.os.removeAll
import go.os.rename
import go.os.statResult
import go.path.filepath.base
import go.path.filepath.clean
import go.path.filepath.evalSymlinksResult
import go.path.filepath.join

/**
 * P-253: the Go bindings of a build in the native `gokt`: the Go packages that the sources name ([scanSource]), `go list` to resolve them, `gokt-bind` through the binding cache
 * (keys of ADR-0036 and P-183) and the Kotlin stubs ([generateStubs]). Ported from the JVM's `GoBindings`, `BindingCache` and `BindRunner` (compiler/driver), which
 * P-260 removed: this is the only binder; the names in parentheses below are of that former JVM code. The tests are launcher/src/test/kotlin/BinderTest.kt.
 *
 * New here: the stubs of a set of bind JSON entries are generated once and kept next to the entries (`<cache>/stubs/<key>`, [stubSetDir]); a build copies them into
 * `build/gokt/bindings` (the IDE's source root) or `build/gokt/compile-stubs`, writing only the files whose bytes changed (P-188). The key is the entries (each a content key
 * already), `bind.nonNull`, the packages imported as a qualifier (P-303) and the generator (this executable).
 */

/** A Go package cannot be bound: the message of the JVM's `BindException` (and its `check` failures). */
class BindProblem(message: String) : Exception(message)

/**
 * The Go packages (sorted, distinct) and the compiler extensions (by name, sorted) that some sources use (`GoBindings.Request`). P-303: [qualifiers] (sorted, distinct, a
 * part of [packages]) are the packages that a source imports as a qualifier (`import go.crypto.sha256`, ADR-0051): only their stubs get the qualifier.
 */
class BindRequest(val packages: List<String>, val extensions: List<String>, val qualifiers: List<String> = emptyList()) {
    fun plus(other: BindRequest): BindRequest = BindRequest(
        (packages + other.packages).distinct().sorted(), (extensions + other.extensions).distinct().sorted(), (qualifiers + other.qualifiers).distinct().sorted(),
    )

    fun same(other: BindRequest): Boolean = packages == other.packages && extensions == other.extensions && qualifiers == other.qualifiers
}

/** P-303: the file below a stubs directory (`build/gokt/bindings/qualifiers.txt`) that lists the packages its stubs were written for as a qualifier, one import path a line. */
const val QUALIFIERS_FILE = "qualifiers.txt"

/** A compiler-shipped extension source (P-98, ADR-0038, `ExtSources.Source`): [name] (`http`), [path] below `gokotlin-ext/`, the text and the Go packages of its header. */
class ExtSource(val name: String, val path: String, val text: String, val goPackages: List<String>)

/** The extension sources of the toolchain on [classpath] ([toolchainSources]), sorted by path; none when no entry has them. */
fun extSourcesOf(classpath: String): List<ExtSource> =
    toolchainSources(classpath, "gokotlin-ext").map { ExtSource(it.path.substringBefore("/"), it.path, it.text, extGoPackages(it.text)) }

/** A Kotlin source that the toolchain's jars carry: [path] below its resource directory and the text. */
class ToolchainSource(val path: String, val text: String)

/**
 * The Kotlin sources in the resource directory [name] (`gokotlin-ext`, `gokotlin-stdlib`) of the jar on [classpath] (or the resource directory, a test's class path) that has them,
 * sorted by path; none when no entry has them.
 */
fun toolchainSources(classpath: String, name: String): List<ToolchainSource> {
    for (entry in classpath.split(pathListSeparator())) {
        if (entry.isEmpty()) continue
        val index = join(entry, name, "index.txt")
        if (isRegularFile(index)) return indexedSources(name, readText(index)) { p -> readOrNullText(join(entry, name, p)) }
        if (!entry.endsWith(".jar") || !isRegularFile(entry)) continue
        val z = try {
            openReader(entry)
        } catch (e: GoError) {
            continue
        }
        try {
            val texts = HashMap<String, String>()
            for (f in z.file) {
                if (!f.name.startsWith("$name/") || f.name.endsWith("/")) continue
                val rc = f.open()
                try {
                    texts[f.name.removePrefix("$name/")] = readAll(rc).decodeToString()
                } finally {
                    rc.close()
                }
            }
            val index = texts["index.txt"] ?: continue
            return indexedSources(name, index) { p -> texts[p] }
        } catch (e: GoError) {
            continue
        } finally {
            z.close()
        }
    }
    return emptyList()
}

/** The sources that [index] (`<name>/index.txt`, one path per line) lists, read with [read], sorted by path (`ExtSources.sources`). */
private fun indexedSources(name: String, index: String, read: (String) -> String?): List<ToolchainSource> {
    val out = ArrayList<ToolchainSource>()
    for (p in index.lines().map { it.trim() }.filter { it.isNotEmpty() }.sortedWith { a, b -> a.compareTo(b) }) {
        val text = read(p) ?: throw GoktException("toolchain resource missing: $name/$p")
        out.add(ToolchainSource(p, text))
    }
    return out
}

private fun readOrNullText(path: String): String? = if (isRegularFile(path)) readText(path) else null

/** The Go packages of the `// gokt-ext-go: a b, c` header lines of an extension source, in order (`ExtSources.goPackagesOf`). */
fun extGoPackages(text: String): List<String> {
    val out = ArrayList<String>()
    for (line in text.lines()) {
        if (!line.startsWith("//")) continue
        val rest = trimJvmSpace(line.substring(2))
        if (!rest.startsWith("gokt-ext-go:")) continue
        for (word in splitJvmSpaceOrComma(trimJvmSpace(rest.removePrefix("gokt-ext-go:")))) if (word.isNotEmpty()) out.add(word)
    }
    return out
}

private fun isJvmSpace(c: Char): Boolean = c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C'

private fun trimJvmSpace(s: String): String {
    var i = 0
    while (i < s.length && isJvmSpace(s[i])) i++
    return s.substring(i)
}

private fun splitJvmSpaceOrComma(s: String): List<String> {
    val out = ArrayList<String>()
    var start = 0
    for (k in 0 until s.length) {
        if (isJvmSpace(s[k]) || s[k] == ',') {
            out.add(s.substring(start, k))
            start = k + 1
        }
    }
    out.add(s.substring(start))
    return out
}

/** What a Go tool run left: its exit code (127: it could not be started) and its output. */
class ToolRun(val exit: Int, val stdout: String, val stderr: String)

/** Runs [name] with [args] in [dir] with the environment [env] (the whole environment; a later entry wins); stdin is empty. */
fun runTool(dir: String, name: String, args: List<String>, env: List<String>): ToolRun {
    val cmd = command(name, *args.toTypedArray())
    cmd.dir = dir
    cmd.env = env.toMutableList()
    val out = Buffer()
    val err = Buffer()
    cmd.stdout = out
    cmd.stderr = err
    try {
        cmd.run()
    } catch (e: GoError) {
        val state = cmd.processState ?: return ToolRun(127, "", "cannot run '$name': ${e.message}. Is Go installed and on PATH?")
        return ToolRun(state.exitCode(), out.string(), err.string())
    }
    return ToolRun(0, out.string(), err.string())
}

/** The directory of the stub set of [key] in the binding cache [cacheRoot]. */
fun stubSetDir(cacheRoot: String, key: String): String = join(cacheRoot, "stubs", key)

/** Bumped when the layout of a stub set directory changes. */
const val STUB_SET_FORMAT = 1

/** The binding cache's gokt-bind JSON schema version (`BindingCache.SCHEMA_VERSION`). */
const val BIND_CACHE_SCHEMA = 1

/** What `gokt-bind` records (`BindingCache.DATA_REVISION` of the removed JVM binder, whose entries stay valid): bump it when `gokt-bind` writes other JSON. */
const val BIND_DATA_REVISION = 14

/** The characters of candidate paths per batched `go list` of [GoBinder.probe]. */
private const val PROBE_ARGS = 8000

private val GO_META_PATTERNS = listOf("all", "std", "cmd", "tool", "work", "local")

/** A path that `go list` takes as one import path and nothing else (`GoBindings.plainImportPath`). */
fun plainImportPath(path: String): Boolean {
    if (path in GO_META_PATTERNS || path.contains("...") || path.startsWith("-")) return false
    for (seg in path.split("/")) {
        if (seg.isEmpty()) return false
        for (k in 0 until seg.length) {
            val c = seg[k]
            val ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '~' || c == '+' || c == '-' || (k > 0 && c == '.')
            if (!ok) return false
        }
    }
    return true
}

/** The stub generator, part of the key of a stub set (a rebuilt `gokt` does not read the stubs of another one): the version and the digest of this executable. */
fun stubGeneratorIdentity(): String {
    val known = generatorIdentity
    if (known != null) return known
    val path = go.os.executableResult().getOrNull()
    val digest = if (path == null) "unknown" else try {
        sha256Hex(readFile(path))
    } catch (e: GoError) {
        "unknown"
    }
    val id = "$GOKT_VERSION $digest"
    generatorIdentity = id
    return id
}

/** The [stubGeneratorIdentity] of this process, computed once (the executable does not change while it runs). */
private var generatorIdentity: String? = null

/**
 * The binder of one build (`GoBindings` of a project): [root] is the Go module (its `go.mod` decides the keys, its required modules are bound too), [work] its `build/gokt`,
 * [cacheRoot] the binding cache ([bindCacheDir]). [bindEnv] are the variables that name the binder (`GOKT_BIND` / `GOKT_BIND_DIR`, [bindEnvironment]); [goVersion] is
 * `go env GOVERSION`. Every message is a whole line for stderr, given to [log] (`gokt: ...`).
 */
class GoBinder(
    val root: String,
    val work: String,
    val cacheRoot: String,
    val transitive: Boolean,
    val extraPackages: List<String>,
    val tags: List<String>,
    val nonNull: List<String>,
    val bindEnv: List<String>,
    val goVersion: String?,
    val ext: List<ExtSource>,
    val log: (String) -> Unit,
    /** P-435: the stubs for the IDE of the required modules ([IdeStubs]); null: none. */
    val ide: IdeStubs? = null,
    /** P-682: the copy of `go.mod` that the Go commands in [root] read and write instead of the project's ([ModuleCopy]); null: the project's own. */
    val modFile: String? = null,
) {
    /** The `go.mod` of this binder; its `go.sum` is next to it. */
    private val goMod = modFile ?: join(root, "go.mod")
    private val verbose = envValue("GOKT_VERBOSE") == "1"
    private val shownCacheLines = mutableSetOf<String>()
    private val shownWarnings = mutableSetOf<String>()
    private val scans = HashMap<String, SourceScan>()
    private val resolved = HashMap<String, String>()
    private val unresolved = mutableSetOf<String>()
    private val listings = HashMap<String, List<String>>()
    private var std: Set<String>? = null
    private var requiredModules: List<String>? = null
    private var binary: String? = null
    private var binderId: String? = null
    private val closures = HashMap<String, String>()
    private val noClosure = mutableSetOf<String>()
    private var closuresOf: String? = null
    private val replacedDigests = HashMap<String, String>()

    /** A variable of the environment the binder sees: [bindEnv] (later entries win), else this process's. */
    fun envValue(key: String): String {
        var found: String? = null
        for (e in bindEnv) if (e.startsWith("$key=")) found = e.substringAfter("=")
        return found ?: getenv(key)
    }

    private fun envSet(key: String): Boolean {
        for (e in bindEnv) if (e.startsWith("$key=")) return true
        return lookupEnv(key).second
    }

    private fun message(text: String) = log("gokt: $text")

    /** The `bind cache hit|miss` lines are for `GOKT_VERBOSE=1` only (P-87), each package once per build; so is the note of a rewritten go.mod (it goes through the same log). */
    private fun cacheLog(line: String) {
        if (verbose && shownCacheLines.add(line.substringAfterLast(" "))) message(line)
    }

    /** The environment of a Go tool of the binder in [dir]: module mode without a workspace, `-mod=mod` (in the project with its [modFile]), the local toolchain (`GoBindings.go`). */
    private fun goEnv(dir: String): List<String> =
        environ() + bindEnv + listOf("GOWORK=off", "GOFLAGS=" + (if (modFile != null && dir == root) modFileGoFlags("", modFile) else "-mod=mod"), "GOTOOLCHAIN=local")

    private fun go(dir: String, args: List<String>): ToolRun = runTool(dir, "go", args, goEnv(dir))

    private fun tagFlag(): List<String> = if (tags.isEmpty()) emptyList() else listOf("-tags=" + tags.joinToString(","))

    // ---------------------------------------------------------------- the names of the sources

    private fun scanOf(file: String): SourceScan {
        val known = scans[file]
        if (known != null) return known
        val scan = scanSource(readText(file))
        scans[file] = scan
        return scan
    }

    /** The `go.*` names of a source (imports, then qualified names) without the `go` root, in source order. */
    private fun goNames(scan: SourceScan): List<List<String>> = (scan.imports + scan.qualified).filter { it.names[0] == "go" }.map { it.names.drop(1) }

    /** The extensions a source uses (`ExtSources.usedBy`). */
    private fun extensionsUsedBy(scan: SourceScan): List<String> {
        val used = (scan.imports + scan.qualified).filter { it.names.size > 1 && it.names[0] == "gokotlin" }.map { it.names[1] }
        return ext.map { it.name }.distinct().sorted().filter { it in used }
    }

    /** The [BindRequest] of [sources] (`GoBindings.request`). */
    fun request(sources: List<String>): BindRequest {
        val scans = sources.map { scanOf(it) }
        resolveAll(scans.flatMap { goNames(it) })
        val exts = scans.flatMap { extensionsUsedBy(it) }.distinct().sorted()
        val extFiles = ext.filter { it.name in exts }
        val packages = ArrayList<String>()
        val qualifiers = ArrayList<String>()
        for (s in scans) {
            for (n in goNames(s)) {
                val p = resolve(n)
                if (p != null) packages.add(p)
            }
            for (i in qualifierImports(s)) {
                val p = resolve(i.names.drop(1))
                if (p != null && stubKotlinNames(p) == i.names) qualifiers.add(p)
            }
        }
        for (f in extFiles) {
            packages.addAll(f.goPackages)
            // an extension source names its packages in its header: an import of one of them as a qualifier is one
            for (i in qualifierImports(scanSource(f.text))) for (p in f.goPackages) if (stubKotlinNames(p) == i.names) qualifiers.add(p)
        }
        return BindRequest(packages.distinct().sorted(), exts, qualifiers.distinct().sorted())
    }

    /**
     * P-303: the imports of a source that may import a Go package as a qualifier: `import go.<names>` without `.*`, with or without an alias. One is, when its names are the
     * Kotlin package of the package it resolves to ([stubKotlinNames]); `import go.crypto.sha256.new` resolves to `crypto/sha256` too, but is a member import.
     */
    private fun qualifierImports(scan: SourceScan): List<ScanName> = scan.imports.filter { !it.allUnder && it.names.size > 1 && it.names[0] == "go" }

    /** P-229: resolves the `go.*` names of [sources] with one batched `go list`, so that the requests of parts of them run none again. */
    fun resolveNames(sources: List<String>) = resolveAll(sources.flatMap { goNames(scanOf(it)) })

    private fun resolve(segments: List<String>): String? {
        val key = segments.joinToString(".")
        if (key in unresolved) return null
        val known = resolved[key]
        if (known != null) return known
        resolveAll(listOf(segments))
        return resolved[key]
    }

    private class ModulePlan(val module: String, val parts: List<String>) {
        val candidates: List<String>
            get() {
                val out = ArrayList<String>()
                for (n in parts.size downTo 1) out.add((listOf(module) + parts.take(n)).joinToString("/"))
                return out
            }
    }

    /** `GoBindings.resolveAll`: the longest standard package; else below the longest module of `go.mod` the longest candidate that loads, else by Kotlin name, else the module. */
    private fun resolveAll(names: List<List<String>>) {
        val openKeys = ArrayList<String>()
        val openNames = HashMap<String, List<String>>()
        for (s in names) {
            val k = s.joinToString(".")
            if (k in unresolved || resolved[k] != null || openNames[k] != null) continue
            openKeys.add(k)
            openNames[k] = s
        }
        if (openKeys.isEmpty()) return
        val standard = standardPackages()
        val planKeys = ArrayList<String>()
        val plans = HashMap<String, ModulePlan>()
        for (key in openKeys) {
            val segments = openNames[key]!!
            var inStd: String? = null
            for (n in segments.size downTo 1) {
                val c = segments.take(n).joinToString("/")
                if (c in standard) {
                    inStd = c
                    break
                }
            }
            val plan = if (inStd == null) modulePlan(segments) else null
            if (plan == null) {
                if (inStd == null) unresolved.add(key) else resolved[key] = inStd
            } else {
                planKeys.add(key)
                plans[key] = plan
            }
        }
        if (planKeys.isNotEmpty()) {
            val exists = probe(root, planKeys.flatMap { plans[it]!!.candidates }.distinct())
            for (key in planKeys) {
                val plan = plans[key]!!
                resolved[key] = plan.candidates.firstOrNull { exists[it] == true } ?: byKotlinName(plan)
            }
        }
    }

    private fun dottedOf(path: String): String = path.split("/").joinToString(".") { seg -> seg.split(".").joinToString(".") { stubSanitize(it) } }

    private fun modulePlan(segments: List<String>): ModulePlan? {
        val dotted = segments.joinToString(".")
        var module: String? = null
        for (m in modules()) {
            val d = dottedOf(m)
            if ((dotted == d || dotted.startsWith("$d.")) && (module == null || m.length > module.length)) module = m
        }
        if (module == null) return null
        val rest = dotted.removePrefix(dottedOf(module)).removePrefix(".")
        return ModulePlan(module, if (rest.isEmpty()) emptyList() else rest.split("."))
    }

    private fun byKotlinName(plan: ModulePlan): String {
        if (plan.parts.isEmpty()) return plan.module
        val packages = moduleListing(plan.module)
        for (n in plan.parts.size downTo 1) {
            val wanted = dottedOf(plan.module) + "." + plan.parts.take(n).joinToString(".")
            val p = packages.firstOrNull { dottedOf(it) == wanted }
            if (p != null) return p
        }
        return plan.module
    }

    private fun moduleListing(module: String): List<String> {
        val state = if (isRegularFile(goMod)) sha256Hex(readFile(goMod)) else ""
        val key = "$module\n$state"
        val known = listings[key]
        if (known != null) return known
        val listed = go(root, listOf("list", "-e") + tagFlag() + listOf("$module/...")).stdout.lines().filter { it.isNotBlank() }
        listings[key] = listed
        return listed
    }

    /** Whether `go list <candidate>` (with the tags) succeeds for each of [candidates]: batched `go list -e`, the doubtful ones asked on their own (`GoBindings.probe`). */
    fun probe(dir: String, candidates: List<String>): Map<String, Boolean> {
        val out = HashMap<String, Boolean>()
        val plain = candidates.distinct().filter { plainImportPath(it) }
        val batches = ArrayList<MutableList<String>>()
        var current: MutableList<String> = ArrayList()
        var size = 0
        for (path in plain) {
            if (current.isNotEmpty() && size + path.length + 1 > PROBE_ARGS) {
                batches.add(current)
                current = ArrayList()
                size = 0
            }
            current.add(path)
            size += path.length + 1
        }
        if (current.isNotEmpty()) batches.add(current)
        for (batch in batches) {
            val r = go(dir, listOf("list", "-e") + tagFlag() + listOf("-f", "{{.ImportPath}}\t{{if .Error}}error{{else if .DepsErrors}}deps{{else}}ok{{end}}") + batch)
            if (r.exit != 0) continue
            val seen = HashMap<String, String>()
            val seenOrder = ArrayList<String>()
            val conflicting = mutableSetOf<String>()
            for (line in r.stdout.lines()) {
                val f = line.split("\t")
                if (f.size != 2 || f[0] !in batch || (f[1] != "ok" && f[1] != "error")) continue
                val was = seen[f[0]]
                if (was == null) {
                    seen[f[0]] = f[1]
                    seenOrder.add(f[0])
                } else if (was != f[1]) {
                    conflicting.add(f[0])
                }
            }
            for (path in seenOrder) if (path !in conflicting) out[path] = seen[path] == "ok"
        }
        for (c in candidates) if (out[c] == null) out[c] = go(dir, listOf("list") + tagFlag() + listOf(c)).exit == 0
        return out
    }

    /** The modules of `go.mod` without the main module (`go list -m all`). */
    private fun modules(): List<String> {
        val known = requiredModules
        if (known != null) return known
        val r = go(root, listOf("list", "-m", "-f", "{{if not .Main}}{{.Path}}{{end}}", "all"))
        if (r.exit != 0) throw BindProblem("go list -m all failed in $root:\n${r.stderr}")
        val listed = r.stdout.lines().filter { it.isNotBlank() }
        requiredModules = listed
        return listed
    }

    private fun standardPackages(): Set<String> {
        val known = std
        if (known != null) return known
        ensureDir(work)
        val r = go(work, listOf("list", "std"))
        if (r.exit != 0) throw BindProblem("go list std failed: ${r.stderr}")
        val set = r.stdout.lines().filter { it.isNotBlank() && !it.startsWith("vendor/") && !it.contains("/internal") && !it.startsWith("internal/") }.toSet()
        std = set
        return set
    }

    // ---------------------------------------------------------------- @GoBlankImport

    /** The problems of the `@file:GoBlankImport("path")` annotations of [sources] (ADR-0013), rendered like diagnostics, the files relative to [projectRoot]. */
    fun blankImportProblems(sources: List<String>, projectRoot: String): List<String> {
        val problems = ArrayList<String>()
        for (source in sources) {
            val shown = (if (source.startsWith("$projectRoot/")) source.substring(projectRoot.length + 1) else source).replace("\\", "/")
            val scan = scanOf(source)
            val simple = listOf("GoBlankImport") + scan.imports.filter { it.names == listOf("gokotlin", "GoBlankImport") && it.alias != null }.map { it.alias!! }
            for (a in scan.fileAnnotations) {
                if (!(a.type == listOf("gokotlin", "GoBlankImport") || (a.type.size == 1 && a.type[0] in simple))) continue
                val arg = a.arguments.firstOrNull { it.name == "path" } ?: a.arguments.firstOrNull { it.name == null } ?: continue
                val path = arg.string ?: continue
                val known = path in standardPackages() || go(root, listOf("list") + tagFlag() + listOf(path)).exit == 0
                if (!known) problems.add("$shown:${a.line}:${a.column}: error: @GoBlankImport(\"$path\"): not a Go package of the standard library or of a module in go.mod")
            }
        }
        return problems
    }

    // ---------------------------------------------------------------- the stubs

    /**
     * The stub files of [request] written below [into] (`go/...` and `gokotlin-ext/...`), sorted, the extension files last (`GoBindings.stubsFor`); none, and nothing written,
     * when it names no Go package. [testOnly]: the Go packages that only the tests import (P-266), whose `bind.nonNull` warnings are not said.
     */
    fun stubsFor(request: BindRequest, into: String, testOnly: List<String> = emptyList(), forIde: Boolean = false): List<String> {
        val extFiles = ext.filter { it.name in request.extensions }
        val packages = request.packages
        // P-435: the packages of the required modules that the IDE reads (`forIde` and not disabled); never part of what a compile is given
        val idePackages = if (forIde && ide != null) idePackagesOf(packages) else emptyMap()
        if (packages.isEmpty() && idePackages.isEmpty()) return emptyList()
        var json = if (packages.isEmpty()) emptyList() else bind(packages)
        // an interface that extends an interface of another standard package (Q168) needs that package bound
        val extra = implementedPackages(json).filter { it !in packages && it in standardPackages() }
        if (extra.isNotEmpty()) json = bind((packages + extra).sorted())
        // P-19 (Q156): the packages that the exported API of the bound packages names get full stubs too, one level deep
        var bound = (packages + extra).distinct()
        if (transitive && json.isNotEmpty()) {
            val deeper = referencedPackages(json).filter { it !in bound }
            if (deeper.isNotEmpty()) {
                try {
                    json = bind((packages + extra + deeper).sorted())
                    bound = (bound + deeper).distinct()
                } catch (e: BindProblem) {
                    message("transitive binding skipped: ${(e.message ?: "").lines().firstOrNull()}")
                }
            }
        }
        // bind.extra (P-03): named by the user, bound whether or not an API names them
        val more = extraPackages.filter { it !in bound }
        if (more.isNotEmpty()) {
            val all = (bound + more).distinct().sorted()
            json = try {
                bind(all)
            } catch (e: BindProblem) {
                throw BindProblem("bind.extra of gokt.yaml: ${e.message}")
            }
            bound = all
        }
        val ideJson = try {
            ideJsonOf(idePackages.mapValues { (_, v) -> v.filter { it !in bound } }.filter { it.value.isNotEmpty() }, bound)
        } catch (e: BinderUnknown) {
            // no binder here: the IDE's extras are not worth a failure of a build that needs none (a build without imports binds nothing)
            if (packages.isNotEmpty()) throw e
            if (verbose) message("IDE stubs skipped: ${e.message}")
            emptyList()
        }
        return writeStubs(json, into, testOnly, request.qualifiers, ideJson) + (if (packages.isEmpty()) emptyList() else writeExtensions(into, extFiles))
    }

    /**
     * P-435: the bind JSON of the IDE-only packages [wanted] (with the compile's [bound] ones, as the stubs of the whole are generated together); a package that cannot be bound
     * is left out of the IDE's set with a note, never an error: all of them at once, else module by module.
     */
    private fun ideJsonOf(wanted: Map<String, List<String>>, bound: List<String>): List<String> {
        val all = ArrayList<String>()
        for (m in wanted.keys.sorted()) all.addAll(wanted[m]!!)
        if (all.isEmpty()) return emptyList()
        try {
            return bind((bound + all).distinct().sorted())
        } catch (e: BindProblem) {
            if (wanted.size == 1) {
                message("IDE stubs skipped: ${(e.message ?: "").lines().firstOrNull()}")
                return emptyList()
            }
        }
        val kept = ArrayList<String>()
        for (m in wanted.keys.sorted()) {
            val group = wanted[m]!!
            try {
                bind((bound + kept + group).distinct().sorted())
                kept.addAll(group)
            } catch (e: BindProblem) {
                message("IDE stubs of $m skipped: ${(e.message ?: "").lines().firstOrNull()}")
            }
        }
        return if (kept.isEmpty()) emptyList() else bind((bound + kept).distinct().sorted())
    }

    /**
     * P-435: the packages of the direct requirements of `go.mod` that the stubs for the IDE get, besides [bound] ones: for each module (not `// indirect`, not `rt`, not
     * [IdeStubs.skipModules]) its root package and its first-level packages ([idePackageSelection]). A module that is not in the Go module cache is skipped with a note (no
     * download, never an error). Per module, sorted, distinct.
     */
    private fun idePackagesOf(bound: List<String>): Map<String, List<String>> {
        val policy = ide ?: return emptyMap()
        val r = go(root, listOf("list", "-m", "-e", "-f", "{{.Path}}\t{{.Main}}\t{{.Indirect}}\t{{.Dir}}", "all"))
        if (r.exit != 0) {
            message("IDE stubs skipped: go list -m all failed: ${r.stderr.lines().firstOrNull { it.isNotBlank() } ?: ""}")
            return emptyMap()
        }
        val out = mutableMapOf<String, List<String>>()
        for (line in r.stdout.lines()) {
            val f = line.split("\t")
            if (f.size < 4 || f[1] == "true" || f[2] == "true" || f[0] == RT_MODULE || f[0] in policy.skipModules) continue
            if (f[3].isEmpty() || !isDirectory(f[3])) {
                message("IDE stubs of ${f[0]} skipped: the module is not in the Go module cache (go mod download ${f[0]})")
                continue
            }
            val listed = go(root, listOf("list", "-e") + tagFlag() + listOf("-f", "{{.ImportPath}}\t{{.Name}}\t{{if or .Error .DepsErrors}}e{{end}}", f[0] + "/...")).stdout
            val packages = ArrayList<IdeCandidate>()
            for (l in listed.lines()) {
                val c = l.split("\t")
                if (c.size >= 2 && c[0].isNotEmpty() && !(c.size >= 3 && c[2] == "e")) packages.add(IdeCandidate(c[0], c[1]))
            }
            val selection = idePackageSelection(f[0], packages, policy.cap)
            if (selection.note != null) message("IDE stubs of ${f[0]}: ${selection.note}")
            val own = selection.packages.filter { it !in bound }.distinct().sorted()
            if (own.isNotEmpty()) out[f[0]] = own
        }
        return out
    }

    private fun bindPackageOf(file: String): BindPackage = try {
        parseBindPackage(readText(file))
    } catch (e: StubGenException) {
        throw BindProblem(e.message ?: "bind JSON")
    }

    private fun referencedPackages(json: List<String>): List<String> {
        val standard = standardPackages()
        val mods = modules()
        return json.flatMap { referencedPackagesOf(bindPackageOf(it)) }.distinct().sorted().filter { p ->
            p != "unsafe" && p != "C" && !"/$p/".contains("/internal/") && !p.startsWith("vendor/") && (p in standard || mods.any { m -> p == m || p.startsWith("$m/") })
        }
    }

    private fun implementedPackages(json: List<String>): List<String> {
        val out = ArrayList<String>()
        for (f in json) for (t in bindPackageOf(f).types) if (t.kind == "interface") for (i in t.implements) out.add(i.iface.substringBeforeLast("."))
        return out.distinct().sorted()
    }

    /**
     * The stubs of the bind JSON [json] in [outDir]`/go` from their stub set ([stubSetDir], generated when it is not there); stale stubs removed. Sorted. [qualifiers]: the
     * packages imported as a qualifier (P-303), listed in [outDir]`/`[QUALIFIERS_FILE] for the readiness check (none: no file).
     */
    private fun writeStubs(json: List<String>, outDir: String, testOnly: List<String>, qualifiers: List<String>, ideJson: List<String> = emptyList()): List<String> {
        val set = stubSet(json, qualifiers)
        for (w in set.warnings) if (shownWarnings.add(w) && !nonNullTestOnly(w, testOnly)) message(w)
        val written = ArrayList<String>()
        for (f in set.files) {
            val target = join(outDir, f.path)
            writeIfChanged(target, f.text)
            written.add(target)
        }
        // P-435: the IDE-only stubs are the files of the whole set that the compile's own set does not have; the compile's files are written from its own set, so they are the same
        // bytes with or without the IDE's, and only they are returned
        val kept = ArrayList(written)
        if (ideJson.isNotEmpty()) {
            val all = stubSet(ideJson, qualifiers)
            val own = written.toSet()
            for (f in all.files) {
                val target = join(outDir, f.path)
                if (target in own) continue
                writeIfChanged(target, f.text)
                kept.add(target)
            }
        }
        pruneTree(join(outDir, "go"), kept, true)
        val list = join(outDir, QUALIFIERS_FILE)
        if (qualifiers.isNotEmpty()) writeIfChanged(list, qualifiers.joinToString("") { "$it\n" }) else if (isRegularFile(list)) remove(list)
        return written.sorted()
    }

    private fun writeExtensions(outDir: String, files: List<ExtSource>): List<String> {
        val root = join(outDir, "gokotlin-ext")
        val written = ArrayList<String>()
        for (f in files) {
            val target = join(root, f.path)
            writeIfChanged(target, f.text)
            written.add(target)
        }
        pruneTree(root, written, true)
        return written.sorted()
    }

    private class StubSet(val files: List<StubFile>, val warnings: List<String>)

    /**
     * The stubs of [json] and the `bind.nonNull` warnings of their generation: read from their set in the cache, or generated and stored there (a temporary directory renamed into
     * place, so that another build that shares the cache sees all of a set or none of it). [qualifiers] (P-303) are part of the key: adding or removing a qualifier import is
     * another set, the same imports find theirs again.
     */
    private fun stubSet(json: List<String>, qualifiers: List<String>): StubSet {
        val sorted = json.sortedBy { base(it) }
        val keyText = StringBuilder()
        val generator = stubGeneratorIdentity()
        keyText.append("stubs=$STUB_SET_FORMAT\ngenerator=$generator\nnonNull=${nonNull.joinToString(",")}\nqualifiers=${qualifiers.joinToString(",")}\n")
        for (f in sorted) keyText.append("json=").append(relSlashPath(cacheRoot, f)).append('\n')
        val key = sha256Text(keyText.toString())
        val dir = stubSetDir(cacheRoot, key)
        val cached = readStubSet(dir)
        if (cached != null) return cached
        val warnings = ArrayList<String>()
        val files = generateStubs(sorted.map { bindPackageOf(it) }, nonNull, qualifiers) { w -> warnings.add(w) }
        val stubs = join(cacheRoot, "stubs")
        ensureDir(stubs)
        val tmp = mkdirTemp(stubs, "tmp-")
        try {
            for (f in files) writeText(join(tmp, f.path), f.text)
            writeText(join(tmp, "warnings.txt"), warnings.joinToString("") { "$it\n" })
            // the list last: a set without it is not read
            writeText(join(tmp, "files.txt"), files.joinToString("") { "${it.path}\n" })
            if (!exists(dir)) {
                try {
                    rename(tmp, dir)
                } catch (e: GoError) {
                    // another build stored the same set first
                }
            }
        } finally {
            if (exists(tmp)) removeAll(tmp)
        }
        return StubSet(files, warnings)
    }

    /** The set in [dir], or null when it is missing or incomplete. */
    private fun readStubSet(dir: String): StubSet? {
        val list = join(dir, "files.txt")
        if (!isRegularFile(list)) return null
        return try {
            val files = ArrayList<StubFile>()
            for (p in readText(list).lines()) {
                if (p.isEmpty()) continue
                files.add(StubFile(p, readText(join(dir, p))))
            }
            val warnings = readText(join(dir, "warnings.txt")).lines().filter { it.isNotEmpty() }
            StubSet(files, warnings)
        } catch (e: GoError) {
            removeAll(dir)
            null
        }
    }

    // ---------------------------------------------------------------- the binding cache (BindingCache)

    /** [shared]: the key is a closure key (P-183). */
    private class Entry(val pkg: String, val dir: String, val shared: Boolean) {
        val file: String get() = join(dir, bindJsonFileName(pkg))
    }

    /** The bind JSON file of each of [packages], binding only the ones without an entry; sorted by file name (`BindingCache.bind`). */
    fun bind(packages: List<String>): List<String> {
        if (!isRegularFile(goMod)) throw BindProblem("no go.mod in $root")
        if (goVersion == null) throw BindProblem("cannot run go env GOVERSION")
        val modHash = sha256Hex(readFile(goMod))
        val environment = BIND_ENV_KEYS.joinToString("\n") { "$it=${envValue(it)}" }
        val binder = binderIdentity()
        val wanted = packages.distinct()
        val entries = entries(wanted, modHash, environment, binder)
        val misses = ArrayList<Entry>()
        for (e in entries) {
            val hit = isRegularFile(e.file)
            cacheLog("bind cache ${if (hit) "hit" else "miss"} ${e.pkg}")
            if (!hit) misses.add(e)
        }
        val files = HashMap<String, String>()
        for (e in entries) files[e.pkg] = e.file
        if (misses.isNotEmpty()) {
            ensureDir(cacheRoot)
            val tmp = mkdirTemp(cacheRoot, "tmp-")
            try {
                runBinder(tmp, misses.map { it.pkg })
                val produced = misses.map { join(tmp, bindJsonFileName(it.pkg)) }
                val absent = produced.firstOrNull { !isRegularFile(it) }
                if (absent != null) throw BindProblem("gokt-bind did not write ${base(absent)}")
                val after = sha256Hex(readFile(goMod))
                if (after == modHash) {
                    for (k in misses.indices) publish(produced[k], misses[k].file, true)
                } else {
                    // P-132 (Q422): the bind's `go list -mod=mod` rewrote go.mod; the entries are kept under the key of the new file too
                    cacheLog("go.mod was rewritten by the Go tool while binding (an unpinned require or a missing go directive): review and commit the change")
                    val again = entries(misses.map { it.pkg }, after, environment, binder)
                    for (k in produced.indices) {
                        val before = misses[k]
                        val now = again[k].file
                        if (!before.shared || now == before.file) publish(produced[k], before.file, false)
                        publish(produced[k], now, false)
                        files[before.pkg] = now
                    }
                }
            } finally {
                removeAll(tmp)
            }
        }
        return wanted.map { files[it]!! }.sortedBy { base(it) }
    }

    private fun entries(packages: List<String>, modHash: String, environment: String, binder: String): List<Entry> {
        val keys = try {
            closureKeys(packages)
        } catch (e: Exception) {
            HashMap()
        }
        var replaces: String? = null
        val out = ArrayList<Entry>()
        for (pkg in packages) {
            val closure = keys[pkg]
            if (closure != null) {
                out.add(Entry(pkg, join(cacheRoot, closureCacheKey(pkg, closure, environment, binder)), true))
            } else {
                if (replaces == null) replaces = replacesDigest()
                out.add(Entry(pkg, join(cacheRoot, goModCacheKey(pkg, modHash, replaces, environment, binder)), false))
            }
        }
        return out
    }

    private fun closureCacheKey(pkg: String, closure: String, environment: String, binder: String): String =
        sha256Text("schema=$BIND_CACHE_SCHEMA\ndata=$BIND_DATA_REVISION\nbinder=$binder\ngo=$goVersion\npkg=$pkg\nclosure=$closure\ntags=${tags.joinToString(",")}\n$environment\n")

    private fun goModCacheKey(pkg: String, modHash: String, replaces: String, environment: String, binder: String): String =
        sha256Text("schema=$BIND_CACHE_SCHEMA\ndata=$BIND_DATA_REVISION\nbinder=$binder\ngo=$goVersion\npkg=$pkg\ngomod=$modHash\nreplaces=$replaces\ntags=${tags.joinToString(",")}\n$environment\n")

    /** Puts [src] at [dst] in one step (moved, or copied to a temporary file next to it first); an entry that exists already stays. */
    private fun publish(src: String, dst: String, move: Boolean) {
        if (isRegularFile(dst)) return
        ensureDir(parentOf(dst))
        if (move) {
            rename(src, dst)
            return
        }
        val tmp = go.os.createTemp(parentOf(dst), "tmp-*.json")
        val tmpName = tmp.name()
        try {
            tmp.write(readFile(src))
            tmp.close()
            rename(tmpName, dst)
        } finally {
            if (exists(tmpName)) remove(tmpName)
        }
    }

    // ---------------------------------------------------------------- gokt-bind (BindRunner)

    /** The `gokt-bind` binary: `GOKT_BIND` when it is a file, else built from `GOKT_BIND_DIR` into `build/gokt/gokt-bind`. */
    private fun bindBinary(): String {
        val known = binary
        if (known != null) return known
        val prebuilt = envValue("GOKT_BIND")
        if (prebuilt.isNotBlank() && isRegularFile(prebuilt)) {
            binary = prebuilt
            return prebuilt
        }
        ensureDir(work)
        val out = absolute(join(work, "gokt-bind"))
        // P-759: no VCS stamp (vcs.revision, vcs.modified): the binary, and so the binder identity of the cache key, depends on the sources and the Go version only
        val r = go(bindDir(), listOf("build", "-buildvcs=false", "-o", out, "."))
        if (r.exit != 0) throw BindProblem("cannot build gokt-bind in ${bindDir()}:\n${r.stderr}${r.stdout}")
        binary = out
        return out
    }

    /** `Gokt.defaultBindDir`: `GOKT_BIND_DIR`; a usable `GOKT_BIND` needs none. A [BinderUnknown] otherwise. */
    fun bindDir(): String {
        val dir = envValue("GOKT_BIND_DIR")
        if (envSet("GOKT_BIND_DIR")) return dir
        val prebuilt = envValue("GOKT_BIND")
        if (prebuilt.isNotBlank() && isFile(prebuilt)) return ""
        throw BinderUnknown("the bind module is unknown: set GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout")
    }

    /** The SHA-256 of the binder (P-132, Q204): part of the cache key; `unresolved` when it cannot be found or read. Public for the tests (P-759). */
    fun binderIdentity(): String {
        val known = binderId
        if (known != null) return known
        val id = try {
            sha256Hex(readFile(bindBinary()))
        } catch (e: BindProblem) {
            "unresolved"
        } catch (e: GoError) {
            "unresolved"
        }
        binderId = id
        return id
    }

    /** `gokt-bind -dir <root> -out <outDir> [-tags a,b] <packages...>` in [root]; stderr is the message of a failure. */
    private fun runBinder(outDir: String, packages: List<String>) {
        val exe = bindBinary()
        val args = listOf("-dir", root, "-out", outDir) + (if (tags.isEmpty()) emptyList() else listOf("-tags", tags.joinToString(","))) + packages
        val extra = ArrayList<String>()
        extra.add("GOWORK=off")
        if (modFile != null) extra.add("GOFLAGS=" + modFileGoFlags(envValue("GOFLAGS"), modFile)) else if (!envSet("GOFLAGS")) extra.add("GOFLAGS=-mod=mod")
        val cmd = command(exe, *args.toTypedArray())
        cmd.dir = root
        cmd.env = (environ() + bindEnv + extra).toMutableList()
        val err = Buffer()
        cmd.stderr = err
        try {
            cmd.run()
        } catch (e: GoError) {
            val state = cmd.processState ?: throw BindProblem("cannot run $exe: ${e.message}")
            throw BindProblem("gokt-bind exited with status ${state.exitCode()}:\n${err.string().trimEnd()}")
        }
    }

    /**
     * P-426: `gokt-bind -check` of [patterns] (the generated packages) in [root]: the exit code (0 type-checks, 3 a generated package does not, 4 nothing could be checked, as
     * `app.ExitInvalid` / `ExitUnchecked`) and the text of stderr, the problems one per line with their Kotlin origin. The environment is the one of the go command of this build
     * (`GOWORK=off`, no `-mod=mod`: the check must not change go.mod).
     */
    fun typeCheck(patterns: List<String>, tests: Boolean, limit: Int): Pair<Int, String> {
        val exe = bindBinary()
        val args = listOf("-check", "-dir", root, "-limit", limit.toString()) + (if (tests) listOf("-test") else emptyList()) + (if (tags.isEmpty()) emptyList() else listOf("-tags", tags.joinToString(","))) + patterns
        val cmd = command(exe, *args.toTypedArray())
        cmd.dir = root
        cmd.env = (environ() + bindEnv + "GOWORK=off").toMutableList()
        val err = Buffer()
        cmd.stderr = err
        try {
            cmd.run()
        } catch (e: GoError) {
            val state = cmd.processState ?: throw BindProblem("cannot run $exe: ${e.message}")
            return Pair(state.exitCode(), err.string().trimEnd())
        }
        return Pair(0, "")
    }

    // ---------------------------------------------------------------- closure keys (P-183)

    /**
     * P-183 (GK-042): for each of [packages] that it can describe, a digest of the Go modules of its import closure (`GoBindings.closureKeys`); none with a vendor directory, a
     * `GOFLAGS` other than `-mod=mod` / `-mod=readonly`, or when the listing would change `go.mod`.
     */
    fun closureKeys(packages: List<String>): Map<String, String> {
        val flags = envValue("GOFLAGS").split(" ", "\t").filter { it.isNotBlank() }
        if (flags.any { it != "-mod=mod" && it != "-mod=readonly" } || exists(join(root, "vendor"))) return HashMap()
        if (!isRegularFile(goMod)) return HashMap()
        val state = sha256Hex(readFile(goMod)) + "\n" + replaceTargets().joinToString(",")
        if (state != closuresOf) {
            closures.clear()
            noClosure.clear()
            replacedDigests.clear()
            closuresOf = state
        }
        val missing = packages.filter { closures[it] == null && it !in noClosure }.distinct()
        if (missing.isNotEmpty()) {
            val found = listClosures(missing)
            for (p in missing) {
                val k = found[p]
                if (k == null) noClosure.add(p) else closures[p] = k
            }
        }
        val out = HashMap<String, String>()
        for (p in packages) {
            val k = closures[p]
            if (k != null) out[p] = k
        }
        return out
    }

    private class ClosureInfo(val ok: Boolean, val module: String?, val deps: List<String>)

    private fun listClosures(packages: List<String>): Map<String, String> {
        val format = "{{.ImportPath}}\t{{if or .Error .DepsErrors}}error{{else}}ok{{end}}\t" +
            "{{with .Module}}{{if .Main}}main{{else}}{{.Path}}@{{.Version}}{{with .Replace}} => {{.Path}}@{{.Version}}{{end}}\t{{.Dir}}{{end}}{{else}}{{if .Standard}}std{{else}}none{{end}}{{end}}\t{{join .Deps \" \"}}"
        // on a copy of go.mod and go.sum (`-modfile`): the project's files are never written; a listing that has to add a requirement changes the graph: no closure keys then
        ensureDir(work)
        val tmp = mkdirTemp(work, "closure-")
        val r: ToolRun
        try {
            val text = readFile(goMod)
            go.os.writeFile(join(tmp, "go.mod"), text, go.os.ModePerm)
            val goSum = join(parentOf(goMod), "go.sum")
            if (isRegularFile(goSum)) go.os.writeFile(join(tmp, "go.sum"), readFile(goSum), go.os.ModePerm)
            r = go(root, listOf("list", "-e", "-mod=mod", "-modfile=" + join(tmp, "go.mod"), "-deps") + tagFlag() + listOf("-f", format) + packages)
            if (!readFile(join(tmp, "go.mod")).contentEquals(text)) return HashMap()
        } finally {
            removeAll(tmp)
        }
        if (r.exit != 0) return HashMap()
        val info = HashMap<String, ClosureInfo>()
        for (line in r.stdout.lines()) {
            val f = line.split("\t")
            if (f.size < 4) continue
            val path = f[0]
            val status = f[1]
            val module = f[2]
            val deps = f[f.size - 1].split(" ").filter { it.isNotBlank() }
            val id: String? = if (module == "std") {
                ""
            } else if (module == "main" || module == "none") {
                null
            } else if (module.contains(" => ") && module.endsWith("@")) {
                // a replacement without a version is a local directory, named by its content
                if (f.size >= 5) module.substringBefore(" => ") + " => local " + replacedContent(f[3]) else null
            } else {
                module
            }
            info[path] = ClosureInfo(status == "ok", id, deps)
        }
        val out = HashMap<String, String>()
        for (p in packages) {
            val own = info[p] ?: continue
            if (!own.ok) continue
            val mods = ArrayList<String>()
            var shareable = true
            for (q in listOf(p) + own.deps) {
                val i = info[q]
                if (i == null || !i.ok || i.module == null) {
                    shareable = false
                    break
                }
                if (i.module.isNotEmpty()) mods.add(i.module)
            }
            if (shareable) out[p] = sha256Text(mods.distinct().sortedWith { a, b -> a.compareTo(b) }.joinToString("\n"))
        }
        return out
    }

    /**
     * sha256 over the relative paths and contents of the files of a locally replaced module in [dir] (`GoBindings.replacedContent`): `.git` and the subdirectories that are
     * modules of their own skipped, symbolic links followed, a loop or an unreadable directory named as such.
     */
    private fun replacedContent(dir: String): String {
        val known = replacedDigests[dir]
        if (known != null) return known
        val lines = HashMap<String, String>()
        walkReplaced(dir, dir, ArrayList(), lines)
        val text = lines.keys.sortedWith { a, b -> a.compareTo(b) }.joinToString("\n") { "$it ${lines[it]}" }
        val digest = sha256Text(text)
        replacedDigests[dir] = digest
        return digest
    }

    private fun walkReplaced(top: String, dir: String, chain: MutableList<String>, lines: MutableMap<String, String>) {
        val real = evalSymlinksResult(dir).getOrNull() ?: dir
        if (real in chain) {
            lines[relSlashPath(top, dir)] = "unreadable FileSystemLoopException"
            return
        }
        val entries = readDirResult(dir).getOrNull()
        if (entries == null) {
            lines[relSlashPath(top, dir)] = "unreadable AccessDeniedException"
            return
        }
        chain.add(real)
        for (e in entries) {
            val p = join(dir, e!!.name())
            val info = statResult(p).getOrNull()
            if (info == null) {
                lines[relSlashPath(top, p)] = "unreadable NoSuchFileException"
                continue
            }
            if (info.isDir()) {
                if (e.name() == ".git" || isRegularFile(join(p, "go.mod"))) continue
                walkReplaced(top, p, chain, lines)
            } else if (info.mode().isRegular()) {
                lines[relSlashPath(top, p)] = sha256Hex(readFile(p))
            }
        }
        chain.removeAt(chain.size - 1)
    }

    // ---------------------------------------------------------------- the local replaces of go.mod (LocalReplaces)

    /** `LocalReplaces.targets`: the targets of the local replaces of `go.mod`, as written, sorted (JVM order) and distinct. */
    private fun replaceTargets(): List<String> {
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
            val right = firstJvmWord(line.substring(arrow + 2).trim()).trim('"', '`')
            if (right == "." || right == ".." || right.startsWith("./") || right.startsWith("../") || right.startsWith("/")) found.add(right)
        }
        return found.distinct().sortedWith { a, b -> a.compareTo(b) }
    }

    /** `LocalReplaces.digest`: the targets and every file below each (relative path and content; `.git`, and `gen/` and `build/` of the module, skipped). */
    private fun replacesDigest(): String {
        val baseDir = clean(absolute(root))
        val skipped = listOf(join(baseDir, "gen"), join(baseDir, "build"))
        val sb = StringBuilder()
        for (target in replaceTargets()) {
            sb.append("replace $target\n")
            val dir = if (go.path.filepath.isAbs(target)) clean(target) else clean(join(baseDir, target))
            if (!exists(dir)) {
                sb.append("missing\n")
                continue
            }
            val files = ArrayList<String>()
            collectReplaceFiles(dir, skipped, files)
            val rels = files.filter { p -> p.split("/").none { it == ".git" } && skipped.none { p == it || p.startsWith("$it/") } }
                .map { if (it == dir) "" else relSlashPath(dir, it) }.sortedWith { a, b -> a.compareTo(b) }
            for (rel in rels) sb.append("$rel ${sha256Hex(readFile(if (rel.isEmpty()) dir else join(dir, rel)))}\n")
        }
        return sha256Text(sb.toString())
    }

    /** The regular files below [start] as `Files.walk` finds them (no symbolic link to a directory followed; a link to a file counts); an unreadable directory is a [BindProblem]. */
    private fun collectReplaceFiles(start: String, skipped: List<String>, out: MutableList<String>) {
        val info = lstatResult(start).getOrNull() ?: throw BindProblem("cannot read $start")
        if (!info.isDir()) {
            if (isRegularFile(start)) out.add(start)
            return
        }
        val entries = readDirResult(start).getOrNull() ?: throw BindProblem("cannot read the directory $start")
        for (e in entries) {
            val p = join(start, e!!.name())
            if (e.isDir()) collectReplaceFiles(p, skipped, out) else if (isRegularFile(p)) out.add(p)
        }
    }
}

/** No binder configured (`GOKT_BIND` / `GOKT_BIND_DIR`): the JVM's `ProjectException`, said as `gokt: <message>`. */
class BinderUnknown(message: String) : Exception(message)

/** `BindingCache.ENV_KEYS`: the environment that changes what `go list` finds (Q36). */
val BIND_ENV_KEYS = listOf("GOFLAGS", "GOTOOLCHAIN", "GOPROXY")

/** The output file name gokt-bind uses for [pkg]: `net/http` -> `net_http.json`. */
fun bindJsonFileName(pkg: String): String = pkg.replace("/", "_") + ".json"

/** The first word of [s] as `split(Regex("\\s+")).first()` (Java's `\s`). */
private fun firstJvmWord(s: String): String {
    var i = 0
    while (i < s.length && !isJvmSpace(s[i])) i++
    return s.substring(0, i)
}

/** [path] relative to [base] with `/`, the path itself when it is not below [base]. */
fun relSlashPath(base: String, path: String): String {
    val r = go.path.filepath.relResult(base, path).getOrNull() ?: return path
    return r.replace("\\", "/")
}

// ---------------------------------------------------------------- generated trees (OutputFiles)

/** Writes [text] to [target] unless it is a regular file with exactly these bytes (P-188: an unchanged file keeps its time, the IDE does not index it again); true when it wrote. */
fun writeIfChanged(target: String, text: String): Boolean {
    val bytes = text.encodeToByteArray()
    val info = lstatResult(target).getOrNull()
    if (info != null && info.mode().isRegular() && info.size() == bytes.size.toLong() && readFile(target).contentEquals(bytes)) return false
    makeParents(parentOf(target))
    if (info != null) removeAll(target) // a directory or a link where the file goes
    writeText(target, text)
    return true
}

/** Creates [dir]; a file of the old tree where a directory is needed is removed first. */
private fun makeParents(dir: String) {
    var p = dir
    while (true) {
        val info = lstatResult(p).getOrNull()
        if (info != null && info.isDir()) break
        if (info != null) {
            remove(p)
            break
        }
        val up = parentOf(p)
        if (up == p) break
        p = up
    }
    ensureDir(dir)
}

/** Removes every file below [root] that is not in [keep], then the directories that became empty; [root] too when [removeEmptyRoot]. Links are removed as files. */
fun pruneTree(root: String, keep: List<String>, removeEmptyRoot: Boolean) {
    val info = lstatResult(root).getOrNull() ?: return
    if (!info.isDir()) return
    val kept = keep.map { clean(absolute(it)) }.toSet()
    pruneDir(clean(absolute(root)), kept, removeEmptyRoot, true)
}

private fun pruneDir(dir: String, kept: Set<String>, removeEmptyRoot: Boolean, isRoot: Boolean) {
    val entries = readDirResult(dir).getOrNull() ?: return
    for (e in entries) {
        val p = join(dir, e!!.name())
        val info = lstatResult(p).getOrNull() ?: continue
        if (info.isDir()) pruneDir(p, kept, removeEmptyRoot, false) else if (p !in kept) remove(p)
    }
    if (isRoot && !removeEmptyRoot) return
    if (listNames(dir).isEmpty()) remove(dir)
}

/** P-435: the stubs for the IDE of the required modules: [skipModules] are not stubbed (their Kotlin API exists: `dependencies:`), [cap] is the most packages of one module. */
class IdeStubs(val skipModules: List<String>, val cap: Int = IDE_PACKAGE_CAP)

/** P-435: the most packages of one required module that the IDE's stubs hold; a module with more gets its root package only. */
const val IDE_PACKAGE_CAP = 40

/** A package of `go list` of a module: its import path and its package name. */
class IdeCandidate(val path: String, val name: String)

/** The packages of one module that the IDE gets ([packages], sorted) and the line that tells why not all of them ([note], else null). */
class IdeSelection(val packages: List<String>, val note: String?)

/**
 * P-435: of the [candidates] (the packages `go list <module>/...` names) the root package and the first-level ones: the import path is [module] or has one more segment. Not
 * `internal`, `testdata`, `vendor`, `example` / `examples`, `cmd`, a package `main`, nor a path with a segment starting with `_` or `.`. More than [cap] of them: the root package alone, with a note.
 */
fun idePackageSelection(module: String, candidates: List<IdeCandidate>, cap: Int): IdeSelection {
    val skipped = listOf("internal", "testdata", "vendor", "example", "examples", "cmd")
    val chosen = ArrayList<String>()
    var root = false
    for (c in candidates) {
        if (c.name == "main") continue
        val rest = if (c.path == module) "" else if (c.path.startsWith("$module/")) c.path.substring(module.length + 1) else continue
        if (rest.isNotEmpty() && rest.contains("/")) continue
        if (rest.isNotEmpty() && (rest in skipped || rest.startsWith("_") || rest.startsWith("."))) continue
        if (rest.isEmpty()) root = true
        chosen.add(c.path)
    }
    chosen.sort()
    if (chosen.size > cap) {
        val only = if (root) listOf(module) else emptyList()
        return IdeSelection(only, "${chosen.size} packages are over the limit of $cap, only the root package is stubbed (bind.extra names more)")
    }
    return IdeSelection(chosen, null)
}
