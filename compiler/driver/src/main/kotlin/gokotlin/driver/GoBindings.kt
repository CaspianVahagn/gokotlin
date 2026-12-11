package gokotlin.driver

import gokotlin.driver.stubgen.NameMapper
import gokotlin.frontend.ExtSources
import gokotlin.frontend.SourceNames
import gokotlin.driver.stubgen.StubGenerator
import gokotlin.driver.stubgen.referencedPackages
import java.nio.file.Files
import java.nio.file.Path

/**
 * The Go bindings of a golden case (S5-07): the Go packages that its sources import (`import go.os.*`), bound with the real `gokt-bind` through the
 * [BindingCache] and turned into Kotlin stubs by [StubGenerator], which `Driver.compile(..., stubs = ...)` hands to the frontend. Only the standard
 * library is bound: the cases are offline and need no `go.mod` of their own beyond an empty module. With a [moduleDir] the packages of the modules that its
 * `go.mod` requires are bound as well (`import go.github.com.google.uuid.*`).
 *
 * [workDir] holds the built `gokt-bind`, the cache and the generated stubs (`<workDir>/bindings/<case>`); [bindDir] is the `bind` module of the repository (unused when `GOKT_BIND` names a built `gokt-bind`).
 */
class GoBindings(
    private val bindDir: Path,
    private val workDir: Path,
    /** The Go module of a project (`gokt build`, S8-01): its `go.mod` decides the cache key and its required modules are bound too. Null: the offline module of a golden case. */
    private val moduleDir: Path? = null,
    /** Bind the packages that the API of the imported ones names, one level deep (P-19, Q156, `bind.transitive: false` of `gokt.yaml` switches it off). */
    private val transitive: Boolean = System.getenv("GOKT_BIND_TRANSITIVE") != "0",
    private val log: (String) -> Unit = {},
    /** `bind.extra` of `gokt.yaml` (P-03, Q220): Go packages bound completely beyond the imported ones and their depth-1 packages, e.g. a type that is two levels away. */
    private val extraPackages: List<String> = emptyList(),
    /** The environment of the Go tools and of `GOKT_BIND`: the one of the caller, not of this JVM (a warm compiler serves several projects, P-49). */
    private val env: Map<String, String> = System.getenv(),
    /** Go build tags (`build.tags`, `--tags`, P-128): the binder loads the packages with them (`go list -tags`) and the cache key holds them. Sorted and distinct by the caller. */
    private val tags: List<String> = emptyList(),
    /** `bind.nonNull` of `gokt.yaml` (P-160, ADR-0048): Go symbols whose results the stubs declare non-null (the built-in defaults apply without it). Applied to the stubs, not to the bind JSON. */
    private val nonNull: List<String> = emptyList(),
    /**
     * The directory of the [BindingCache] (default `<workDir>/cache`). P-183 (GK-042): the projects of one workspace share one (`gokt build` passes the cache of the
     * `go.work` that lists the project); with a [moduleDir] the entries are keyed by the import closure of each package ([closureKeys]), not by the project's `go.mod`.
     */
    private val cacheDir: Path? = null,
) {
    private class Proc(val exit: Int, val stdout: String, val stderr: String)

    /** `-tags=a,b` for a `go list` that decides whether a package exists (a package whose files are all excluded by a tag does not), nothing without tags. */
    private fun tagFlag(): Array<String> = if (tags.isEmpty()) emptyArray() else arrayOf("-tags=" + tags.joinToString(","))

    /** Runs a Go tool in [dir], module mode without a workspace. */
    private fun go(dir: Path, vararg cmd: String): Proc {
        val pb = gokotlin.goast.ToolEnv.apply(ProcessBuilder(*cmd).directory(dir.toFile()), env)
        pb.environment().putAll(mapOf("GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOTOOLCHAIN" to "local"))
        val p = try { pb.start() } catch (e: java.io.IOException) { return Proc(127, "", "cannot run '${cmd[0]}': ${e.message}. Is Go installed and on PATH?") }
        p.outputStream.close()
        var err = ""
        val errReader = kotlin.concurrent.thread(isDaemon = true) { err = p.errorStream.readBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        val exit = p.waitFor()
        errReader.join()
        return Proc(exit, out, err)
    }

    /** The packages whose `bind cache hit|miss` line was shown: a package that a second pass of the same build binds again is not logged twice (P-87). */
    private val shownCacheLines = HashSet<String>()

    /** The `bind.nonNull` warnings already shown: a second pass of the same build does not repeat them. */
    private val shownWarnings = HashSet<String>()

    /** The `bind cache hit|miss` lines are for `GOKT_VERBOSE=1` only (P-87); the other messages of [log] are always shown. */
    private val cacheLog: (String) -> Unit = if (verboseEnabled(env)) { line -> if (shownCacheLines.add(line.substringAfterLast(' '))) log(line) } else { _ -> }

    private val lock = Any()
    private var binary: Path? = null
    private var std: Set<String>? = null

    /**
     * The stub files for the Go packages that [sources] import, empty when they import none. P-98 (ADR-0038): a source that imports a compiler-shipped extension
     * (`import gokotlin.http.*`, [ExtSources]) also binds the Go packages of that extension, and the extension sources (all `inline`) are written below
     * `<bindings>/gokotlin-ext/<name>/` and returned with the stubs: they are analysed with the program, no Go is generated for them.
     */
    fun stubsFor(case: String, sources: List<Path>): List<Path> = stubsFor(case, request(sources))

    /**
     * What [stubsFor] binds for some sources: the Go packages (sorted, distinct) and the compiler extensions (by name, sorted) that they use. A function of each file on its own, so the
     * request of two sets of files is the [plus] of theirs (P-173: the stubs of the sources and the tests are compared with the ones of the sources alone).
     */
    data class Request(val packages: List<String>, val extensions: List<String>) {
        operator fun plus(other: Request) = Request((packages + other.packages).distinct().sorted(), (extensions + other.extensions).distinct().sorted())
    }

    /**
     * The [Request] of [sources]: their `import go.*` directives and qualified `go.*` names, and the extensions they import with the Go packages of those. P-200: the names
     * are read from the parsed sources ([SourceNames]), so every form of a directive that the frontend accepts binds its package.
     */
    fun request(sources: List<Path>): Request {
        val names = sources.map { namesOf(Files.readString(it)) }
        resolveAll(names.flatMap { goNames(it) }) // P-229: the names of all sources in one go, not one `go list` per name
        val exts = names.flatMap { ExtSources.usedBy(it) }.distinct().sorted()
        val extFiles = ExtSources.sources().filter { it.name in exts }
        return Request((names.flatMap { importedPackages(it) } + extFiles.flatMap { it.goPackages }).distinct().sorted(), exts)
    }

    /**
     * P-229: resolves the `go.*` names of [sources] to Go packages with one batched `go list` ([resolveAll]), so that the [request]s of parts of them that follow (the sources
     * alone, then the tests, P-173) run none again. The same `go list` calls as the requests themselves would run, only fewer.
     */
    fun resolveNames(sources: List<Path>) = resolveAll(sources.flatMap { goNames(namesOf(Files.readString(it))) })

    /** The [SourceNames] per source text: a build asks for the request of the same sources several times (P-173: sources alone, sources and tests). Lookups only. */
    private val parsed = HashMap<String, SourceNames>()

    private fun namesOf(text: String): SourceNames = synchronized(parsed) { parsed[text] } ?: SourceNames.of(text).also { synchronized(parsed) { parsed[text] = it } }

    /**
     * The stub files of [request]; see [stubsFor]. They are written below [into], default `<work>/bindings/<case>` (the IDE's source root for a project); P-188: `gokt build` writes
     * the stubs it compiles with elsewhere when the IDE's set (sources and tests) is a different one, so the IDE's files are not written twice per build.
     */
    fun stubsFor(case: String, request: Request, into: Path? = null): List<Path> {
        val extFiles = ExtSources.sources().filter { it.name in request.extensions }
        val packages = request.packages
        if (packages.isEmpty()) return emptyList()
        synchronized(lock) {
            val module = moduleDir ?: workDir.resolve("module")
            Files.createDirectories(module)
            val goMod = module.resolve("go.mod")
            // the scratch module of loose sources is ours: rewrite it when the `go` line moved (P-50), a project's go.mod (moduleDir) is never touched
            val scratch = "module goldencase\n\ngo 1.26\n"
            if (!Files.isRegularFile(goMod) || (moduleDir == null && Files.readString(goMod) != scratch)) Files.writeString(goMod, scratch)
            val cache = BindingCache(
                cacheDir ?: workDir.resolve("cache"), BindRunner(binary = bindBinary(), env = env, tags = tags), { BindingCache.goToolchainVersion(env) }, log = cacheLog, env = env, tags = tags,
                closureKeys = if (moduleDir != null) ::closureKeys else null,
            )
            var json = cache.bind(module, packages)
            // an interface that extends an interface of another standard package (`http.ResponseWriter` is an `io.Writer`, Q168) needs that package bound: the Kotlin supertype is its stub interface
            val extra = implementedPackages(json).filter { it !in packages && it in standardPackages() }
            if (extra.isNotEmpty()) json = cache.bind(module, (packages + extra).sorted())
            // P-19 (Q156): the packages that the exported API of the bound packages names get full stubs too, one level deep (their own dependencies stay opaque), so a Go interface
            // of another package (`net.Conn`) is an interface that Kotlin can implement. Decided by the API alone, not by the members the program calls: the cache keys do not move.
            var bound = (packages + extra).toSet()
            if (transitive) {
                val deeper = referencedPackages(json).filter { it !in bound }
                if (deeper.isNotEmpty()) {
                    try { json = cache.bind(module, (packages + extra + deeper).sorted()); bound = bound + deeper } catch (e: BindException) { log("transitive binding skipped: ${e.message?.lineSequence()?.firstOrNull()}") }
                }
            }
            // bind.extra (P-03): named by the user, bound whether or not an API names them (they are standard packages or packages of go.mod modules, else the binding fails with their name)
            val more = extraPackages.filter { it !in bound }
            if (more.isNotEmpty()) {
                val all = (bound + more).sorted()
                json = try { cache.bind(module, all) } catch (e: BindException) { throw BindException("bind.extra of gokt.yaml: ${e.message}") }
            }
            val outDir = into ?: workDir.resolve("bindings").resolve(case)
            val stubs = StubGenerator.generate(json, outDir, nonNull) { w -> if (shownWarnings.add(w)) log(w) }
            return stubs + writeExtensions(outDir, extFiles)
        }
    }

    /**
     * Writes [files] below `<outDir>/gokotlin-ext/` (stale ones removed; the IDE reads the directory as a source root next to `go/`) and returns them, sorted. An unchanged file is
     * not written again (P-188, [OutputFiles]).
     */
    private fun writeExtensions(outDir: Path, files: List<ExtSources.Source>): List<Path> {
        val root = outDir.resolve("gokotlin-ext")
        val written = files.map { f -> root.resolve(f.path).also { OutputFiles.write(it, f.text) } }
        OutputFiles.prune(root, written, removeEmptyRoot = true)
        return written.sorted()
    }

    /**
     * The packages named in the exported API of the packages of [json] ([referencedPackages]) that can be bound: standard packages and the packages of the modules of `go.mod`
     * (a package of another module would have to be fetched; `unsafe` and `C` are no packages to bind), sorted.
     */
    private fun referencedPackages(json: List<Path>): List<String> {
        val std = standardPackages()
        val modules = moduleDir?.let { modules(it) }.orEmpty()
        return json.flatMap { f -> gokotlin.driver.stubgen.BindPackage.parse(Files.readString(f)).referencedPackages() }.distinct().sorted()
            .filter { it != "unsafe" && it != "C" && "/internal/" !in "/$it/" && !it.startsWith("vendor/") && (it in std || modules.any { m -> it == m || it.startsWith("$m/") }) }
    }

    /** The packages of the interfaces that the interface types of [json] implement (the interface-to-interface `implements` of `gokt-bind`), sorted. */
    private fun implementedPackages(json: List<Path>): List<String> =
        json.flatMap { f -> gokotlin.driver.stubgen.BindPackage.parse(Files.readString(f)).types.filter { it.kind == "interface" }.flatMap { t -> t.implements.map { it.iface.substringBeforeLast('.') } } }.distinct().sorted()

    /**
     * The problems of the `@file:GoBlankImport("path")` annotations of [sources] (ADR-0013), rendered like diagnostics (`file.kt:1:1: error: ...`, files shown
     * relative to [root] when given): the path must be a standard package or a package of a module of `go.mod`. The package is not bound. P-205: the annotations are
     * read from the parsed file ([blankImports]), at the position of the annotation.
     */
    fun blankImportProblems(sources: List<Path>, root: Path?): List<String> {
        val problems = ArrayList<String>()
        for (source in sources) {
            val shown = (if (root != null && source.toAbsolutePath().startsWith(root.toAbsolutePath())) root.toAbsolutePath().relativize(source.toAbsolutePath()) else source).toString().replace('\\', '/')
            for (b in blankImports(namesOf(Files.readString(source)))) {
                val known = b.path in standardPackages() || moduleDir?.let { go(it, "go", "list", *tagFlag(), b.path).exit == 0 } == true
                if (!known) problems += "$shown:${b.line}:${b.column}: error: @GoBlankImport(\"${b.path}\"): not a Go package of the standard library or of a module in go.mod"
            }
        }
        return problems
    }

    /** A `@file:GoBlankImport` of a source with its path (a string literal) and position. */
    private class BlankImport(val path: String, val line: Int, val column: Int)

    /**
     * The `@file:GoBlankImport(path)` annotations of a source, in order: the type written `GoBlankImport`, `gokotlin.GoBlankImport` or the alias of an
     * `import gokotlin.GoBlankImport as ...`, the path the first positional or the `path =` argument when it is a string literal (another argument is the backend's
     * `@GoBlankImport needs a string literal`).
     */
    private fun blankImports(names: SourceNames): List<BlankImport> {
        val simple = setOf(BLANK_IMPORT_NAME) + names.imports.filter { it.names == BLANK_IMPORT_TYPE && it.alias != null }.map { it.alias!! }
        return names.fileAnnotations.filter { a -> a.type == BLANK_IMPORT_TYPE || (a.type.size == 1 && a.type[0] in simple) }.mapNotNull { a ->
            val arg = a.arguments.firstOrNull { it.name == "path" } ?: a.arguments.firstOrNull { it.name == null }
            arg?.string?.let { BlankImport(it, a.line, a.column) }
        }
    }

    /** The Go import paths named by the `import go.<path>` directives and the qualified `go.<path>` names of [source] (one `.kt` file); see [importedPackages]. */
    fun importedPackages(source: String): List<String> = SourceNames.of(source).let { names -> resolveAll(goNames(names)); importedPackages(names) }

    /**
     * The Go import paths that the `import go.<path>` directives of a source name, then the ones that its fully qualified names (`go.compress.gzip.newReader(f)` in the body,
     * a type `go.net.http.Request`) reach without an import (P-60), in source order: for each name the longest prefix of its path that is a package. Only standard packages and
     * packages of the modules of `go.mod` count; a name that reaches none binds nothing (the frontend reports it, P-60).
     */
    private fun importedPackages(names: SourceNames): List<String> = goNames(names).mapNotNull { resolve(it) }

    /** The `go.*` names of a source (imports, then qualified names) without the `go` root, in source order. */
    private fun goNames(names: SourceNames): List<List<String>> = (names.imports + names.qualified).filter { it.names[0] == GO_ROOT }.map { it.names.drop(1) }

    /** The packages that [resolveAll] found per dotted name (P-173 asks twice per build: sources alone, sources and tests). Lookups only. */
    private val resolved = HashMap<String, String?>()

    /** Held while names are resolved: two requests of one build do not run the same `go list` twice. Taken before [lock] (through [standardPackages]), never inside it. */
    private val resolveLock = Any()

    private fun resolve(segments: List<String>): String? {
        val key = segments.joinToString(".")
        synchronized(resolved) { if (resolved.containsKey(key)) return resolved[key] }
        resolveAll(listOf(segments))
        return synchronized(resolved) { resolved[key] }
    }

    /**
     * Resolves the dotted names [names] (Kotlin segments below `go`) that are not resolved yet, into [resolved]. Per name, as before P-229: the longest prefix that is a standard
     * package; else, below the longest module of `go.mod` that the name starts with ([modulePlan]), the longest candidate that `go list` loads without an error; else the
     * longest one whose Kotlin name is a package of that module (`go list -e <module>/...`); else the module. P-229: the candidates of all names are probed with one
     * `go list -e` ([probe]) instead of one `go list` each (the shorter candidates of a name are asked too when a longer one is a package; they are directories of that path),
     * and the listing of a module is made once per `go.mod` state ([moduleListing]), not once per name.
     */
    private fun resolveAll(names: List<List<String>>) {
        synchronized(resolveLock) {
            val open = LinkedHashMap<String, List<String>>()
            synchronized(resolved) { for (s in names) { val k = s.joinToString("."); if (!resolved.containsKey(k)) open.putIfAbsent(k, s) } }
            if (open.isEmpty()) return
            val std = standardPackages()
            val found = LinkedHashMap<String, String?>()
            val plans = LinkedHashMap<String, ModulePlan>()
            for ((key, segments) in open) {
                val inStd = (segments.size downTo 1).map { segments.take(it).joinToString("/") }.firstOrNull { it in std }
                val plan = if (inStd == null) modulePlan(segments) else null
                if (plan == null) found[key] = inStd else plans[key] = plan
            }
            val dir = moduleDir
            if (dir != null && plans.isNotEmpty()) {
                val exists = probe(dir, plans.values.flatMap { it.candidates }.distinct())
                for ((key, plan) in plans) found[key] = plan.candidates.firstOrNull { exists[it] == true } ?: byKotlinName(dir, plan)
            }
            synchronized(resolved) { resolved.putAll(found) }
        }
    }

    /** A name below a required [module]: the [parts] below it (Kotlin names) and the package paths that they may name, longest first. */
    private class ModulePlan(val module: String, val parts: List<String>) {
        val candidates: List<String> = (parts.size downTo 1).map { n -> (listOf(module) + parts.take(n)).joinToString("/") }
    }

    private fun dottedOf(path: String) = path.split('/').joinToString(".") { seg -> seg.split('.').joinToString(".") { NameMapper.sanitize(it) } }

    /**
     * `[github, com, google, uuid, UUID]` -> module `github.com/google/uuid`, parts `[UUID]` when a required module is named so (the longest module wins, the rest is the path below it),
     * null without a [moduleDir] or such a module. The Kotlin name is the sanitized one of the stub package ([NameMapper.kotlinPackage]): `github.com/gin-gonic/gin` is `github.com.gin_gonic.gin`.
     */
    private fun modulePlan(segments: List<String>): ModulePlan? {
        val dir = moduleDir ?: return null
        val dotted = segments.joinToString(".")
        val module = modules(dir).filter { dotted == dottedOf(it) || dotted.startsWith(dottedOf(it) + ".") }.maxByOrNull { it.length } ?: return null
        val rest = dotted.removePrefix(dottedOf(module)).removePrefix(".")
        // the segments below the module are directories, the last ones may be a type or function of the package (`.UUID`): the longest existing package wins
        return ModulePlan(module, if (rest.isEmpty()) emptyList() else rest.split('.'))
    }

    /** No candidate of [plan] is a package: a directory with a character that the Kotlin name replaced (`foo-bar` is `foo_bar`), matched by its Kotlin name; else the module. */
    private fun byKotlinName(dir: Path, plan: ModulePlan): String {
        if (plan.parts.isEmpty()) return plan.module
        val packages = moduleListing(dir, plan.module)
        for (n in plan.parts.size downTo 1) {
            val wanted = dottedOf(plan.module) + "." + plan.parts.take(n).joinToString(".")
            packages.firstOrNull { dottedOf(it) == wanted }?.let { return it }
        }
        return plan.module
    }

    /** `go list -e <module>/...` by module and the digest of `go.mod` it was listed with (a probe with `-mod=mod` may have changed the build list). Under [resolveLock]. */
    private val listings = HashMap<String, List<String>>()

    private fun moduleListing(dir: Path, module: String): List<String> {
        val state = runCatching { sha256(Files.readAllBytes(dir.resolve("go.mod"))) }.getOrDefault("")
        return listings.getOrPut("$module\n$state") { go(dir, "go", "list", "-e", *tagFlag(), "$module/...").stdout.lines().filter { it.isNotBlank() } }
    }

    /**
     * Whether `go list <candidate>` (with the tags) exits with 0 for each of [candidates]: `go list -e` over all of them; without `-e` the command fails when a package that it
     * names has an `Error` of its own (one of a package that it imports, `DepsErrors`, does not fail it). An error can depend on the order in which the named packages are
     * loaded (the `import cycle` error is on the package of the cycle that is loaded first), so a package with errors below it is asked on its own; so is a candidate that is
     * not a plain import path (a pattern or a version query: one argument could change the whole command), one that the output does not name, or the candidates of a batch
     * that fails as a whole. Batches of at most [PROBE_ARGS] characters of arguments.
     */
    internal fun probe(dir: Path, candidates: List<String>): Map<String, Boolean> {
        val out = HashMap<String, Boolean>()
        val plain = candidates.distinct().filter { plainImportPath(it) }
        val batches = ArrayList<MutableList<String>>()
        var size = 0
        for (c in plain) {
            if (batches.isEmpty() || size + c.length + 1 > PROBE_ARGS) { batches += ArrayList<String>(); size = 0 }
            batches.last() += c; size += c.length + 1
        }
        for (batch in batches) {
            val r = go(dir, "go", "list", "-e", *tagFlag(), "-f", "{{.ImportPath}}\t{{if .Error}}error{{else if .DepsErrors}}deps{{else}}ok{{end}}", *batch.toTypedArray())
            if (r.exit != 0) continue
            val asked = batch.toSet()
            val seen = HashMap<String, String>()
            val conflicting = HashSet<String>()
            for (line in r.stdout.lines()) {
                val f = line.split('\t')
                if (f.size != 2 || f[0] !in asked || (f[1] != "ok" && f[1] != "error")) continue
                if (seen.putIfAbsent(f[0], f[1]).let { it != null && it != f[1] }) conflicting += f[0]
            }
            for ((path, status) in seen) if (path !in conflicting) out[path] = status == "ok"
        }
        for (c in candidates) if (c !in out) out[c] = go(dir, "go", "list", *tagFlag(), c).exit == 0
        return out
    }

    private var requiredModules: List<String>? = null

    /** The closure keys found so far ([closureKeys]), null for a package that has none; valid for [closuresOf], the digest of `go.mod` they were computed with. Lookups only. */
    private val closures = HashMap<String, String?>()
    private var closuresOf: String? = null

    /** The content digests of the directories of locally replaced modules ([replacedContent]) by absolute path. Lookups only. */
    private val replacedDigests = HashMap<String, String>()

    /**
     * P-183 (GK-042): for each of [packages] that it can describe, a digest of the Go modules of its import closure in [moduleDir]: the package and every package it
     * imports, directly or not (`go list -deps`), each by its module path and version and, when replaced, the replacement's path and version, or for a local
     * replacement the content of its directory ([replacedContent]). Standard packages add nothing (the Go version is part of the key). This is all that the bind JSON
     * of the package depends on besides what [BindingCache] keys anyway (Go version, binder, tags, the `go` environment), and it does not depend on the project, so the
     * projects of a workspace share the entry (another module line, other requirements elsewhere in the graph, a replace target written as another relative path).
     *
     * Left out, so keyed by `go.mod` as before: a package of the main module or one that imports one (its files are not part of any key), a package that `go list`
     * reports an error for in its closure, every package when the listing has to add a requirement to `go.mod` (the bind's `go list -mod=mod` changes the graph then),
     * and every package when the module has a `vendor` directory or `GOFLAGS` (of the caller) sets anything but `-mod=mod` / `-mod=readonly` (the binder could then read
     * other files than the module graph says). `go list` works on a copy of `go.mod` and `go.sum`, so it never writes the project's files. Empty when it cannot run.
     */
    internal fun closureKeys(packages: List<String>): Map<String, String> {
        val dir = moduleDir ?: return emptyMap()
        val flags = env["GOFLAGS"].orEmpty().split(' ', '\t').filter { it.isNotBlank() }
        if (flags.any { it != "-mod=mod" && it != "-mod=readonly" } || Files.exists(dir.resolve("vendor"))) return emptyMap()
        val goMod = dir.resolve("go.mod")
        val state = runCatching { sha256(Files.readAllBytes(goMod)) + "\n" + LocalReplaces.targets(dir).joinToString(",") }.getOrNull() ?: return emptyMap()
        synchronized(closures) {
            if (state != closuresOf) { closures.clear(); replacedDigests.clear(); closuresOf = state }
            val missing = packages.filter { it !in closures }.distinct()
            if (missing.isNotEmpty()) {
                val found = listClosures(dir, missing)
                for (p in missing) closures[p] = found[p]
            }
            return packages.mapNotNull { p -> closures[p]?.let { p to it } }.toMap()
        }
    }

    /** One `go list -deps` over [packages]: the closure key of each that has one (see [closureKeys]). */
    private fun listClosures(dir: Path, packages: List<String>): Map<String, String> {
        val format = "{{.ImportPath}}\t{{if or .Error .DepsErrors}}error{{else}}ok{{end}}\t" +
            "{{with .Module}}{{if .Main}}main{{else}}{{.Path}}@{{.Version}}{{with .Replace}} => {{.Path}}@{{.Version}}{{end}}\t{{.Dir}}{{end}}{{else}}{{if .Standard}}std{{else}}none{{end}}{{end}}\t{{join .Deps \" \"}}"
        // on a copy of go.mod and go.sum (`-modfile`): `-mod=mod` may add the go.sum lines that loading a package needs, as the bind does (a program's first build has
        // none for the modules of its library), and never writes the project's files; a listing that has to add a requirement changes the graph: no closure keys then
        Files.createDirectories(workDir)
        val tmp = Files.createTempDirectory(workDir, "closure-")
        val r = try {
            val goMod = Files.readAllBytes(dir.resolve("go.mod"))
            Files.write(tmp.resolve("go.mod"), goMod)
            dir.resolve("go.sum").takeIf { Files.isRegularFile(it) }?.let { Files.copy(it, tmp.resolve("go.sum")) }
            val listed = go(dir, "go", "list", "-e", "-mod=mod", "-modfile=" + tmp.resolve("go.mod"), "-deps", *tagFlag(), "-f", format, *packages.toTypedArray())
            if (!Files.readAllBytes(tmp.resolve("go.mod")).contentEquals(goMod)) return emptyMap()
            listed
        } finally {
            tmp.toFile().deleteRecursively()
        }
        if (r.exit != 0) return emptyMap()
        class Info(val ok: Boolean, val module: String?, val deps: List<String>)
        val info = HashMap<String, Info>()
        for (line in r.stdout.lines()) {
            val f = line.split('\t')
            if (f.size < 4) continue
            val (path, status, module) = f
            val deps = f.last().split(' ').filter { it.isNotBlank() }
            val id = when {
                module == "std" -> ""
                module == "main" || module == "none" -> null
                else -> {
                    // `path@version => replacement@version` then the directory: a replacement without a version is a local directory, named by its content, not by the path
                    // as written (`../dep` and `../../dep` from two projects are the same files)
                    val dirOf = f.getOrNull(3).takeIf { f.size >= 5 }
                    if (module.contains(" => ") && module.endsWith("@")) dirOf?.let { module.substringBefore(" => ") + " => local " + replacedContent(Path.of(it)) } else module
                }
            }
            info[path] = Info(status == "ok", id, deps)
        }
        val out = HashMap<String, String>()
        for (p in packages) {
            val own = info[p] ?: continue
            if (!own.ok) continue
            val modules = java.util.TreeSet<String>()
            var shareable = true
            for (q in listOf(p) + own.deps) {
                val i = info[q]
                if (i == null || !i.ok || i.module == null) { shareable = false; break }
                if (i.module.isNotEmpty()) modules += i.module
            }
            if (shareable) out[p] = sha256(modules.joinToString("\n").toByteArray())
        }
        return out
    }

    /**
     * sha256 over the relative paths and contents of the files of a locally replaced module in [dir] (sorted); `.git` and the subdirectories that are modules of their own
     * (a `go.mod`; Go leaves them out of the module, a project below a replaced `..` is one) are skipped. Symbolic links are followed (Go reads a package through one);
     * a link that loops is named as such. The same content in another place is the same digest.
     */
    private fun replacedContent(dir: Path): String = replacedDigests.getOrPut(dir.toString()) {
        val lines = java.util.TreeMap<String, String>()
        Files.walkFileTree(dir, java.util.EnumSet.of(java.nio.file.FileVisitOption.FOLLOW_LINKS), Int.MAX_VALUE, object : java.nio.file.SimpleFileVisitor<Path>() {
            override fun visitFileFailed(f: Path, e: java.io.IOException): java.nio.file.FileVisitResult {
                lines[dir.relativize(f).toString().replace('\\', '/')] = "unreadable ${e.javaClass.simpleName}"
                return java.nio.file.FileVisitResult.CONTINUE
            }
            override fun preVisitDirectory(d: Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult =
                if (d != dir && (d.fileName.toString() == ".git" || Files.isRegularFile(d.resolve("go.mod")))) java.nio.file.FileVisitResult.SKIP_SUBTREE else java.nio.file.FileVisitResult.CONTINUE
            override fun visitFile(f: Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                if (Files.isRegularFile(f)) lines[dir.relativize(f).toString().replace('\\', '/')] = sha256(Files.readAllBytes(f))
                return java.nio.file.FileVisitResult.CONTINUE
            }
        })
        sha256(lines.entries.joinToString("\n") { "${it.key} ${it.value}" }.toByteArray())
    }

    private fun sha256(bytes: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** The modules of `go.mod` without the main module, through `go list -m`. */
    private fun modules(dir: Path): List<String> = requiredModules ?: run {
        val r = go(dir, "go", "list", "-m", "-f", "{{if not .Main}}{{.Path}}{{end}}", "all")
        check(r.exit == 0) { "go list -m all failed in $dir:\n${r.stderr}" }
        r.stdout.lines().filter { it.isNotBlank() }.also { requiredModules = it }
    }

    private fun standardPackages(): Set<String> = std ?: synchronized(lock) {
        std ?: run {
            Files.createDirectories(workDir)
            val r = go(workDir, "go", "list", "std")
            check(r.exit == 0) { "go list std failed: ${r.stderr}" }
            r.stdout.lines().filter { it.isNotBlank() && !it.startsWith("vendor/") && "/internal" !in it && !it.startsWith("internal/") }.toSet().also { std = it }
        }
    }

    private fun bindBinary(): Path = binary ?: prebuilt() ?: run {
        Files.createDirectories(workDir)
        val out = workDir.resolve("gokt-bind").toAbsolutePath()
        val r = go(bindDir, "go", "build", "-o", out.toString(), ".")
        check(r.exit == 0) { "cannot build gokt-bind in $bindDir:\n${r.stderr}${r.stdout}" }
        out.also { binary = it }
    }

    /** A `gokt-bind` that the caller built (`GOKT_BIND`, set by the Gradle plugin, S8-06): no `bind` checkout is needed then. */
    private fun prebuilt(): Path? = env["GOKT_BIND"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) }?.takeIf { Files.isRegularFile(it) }?.also { binary = it }

    internal companion object {
        private const val BLANK_IMPORT_NAME = "GoBlankImport"
        private val BLANK_IMPORT_TYPE = listOf("gokotlin", BLANK_IMPORT_NAME)
        /** The first name of a Go package's Kotlin name (`go.net.http`). */
        private const val GO_ROOT = "go"

        /** The characters of candidate paths per batched `go list` of [probe] (well below the 32 k of a Windows command line). */
        private const val PROBE_ARGS = 8000

        private val PLAIN_SEGMENT = Regex("[A-Za-z0-9_~+-][A-Za-z0-9._~+-]*")

        /** Go's meta-patterns: an argument named so is not an import path. */
        private val META = setOf("all", "std", "cmd", "tool", "work", "local")

        /**
         * A path that `go list` takes as one import path and nothing else: segments of letters, digits and `._~+-` that do not start with `.`, no `...` pattern, no
         * `@version`, no meta-pattern, no leading `-`, `.` or `/`.
         */
        fun plainImportPath(path: String): Boolean =
            path !in META && "..." !in path && path.split('/').all { PLAIN_SEGMENT.matches(it) } && !path.startsWith("-")
    }
}
