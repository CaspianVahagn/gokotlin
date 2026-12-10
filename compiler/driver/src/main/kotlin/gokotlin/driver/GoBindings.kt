package gokotlin.driver

import gokotlin.driver.stubgen.NameMapper
import gokotlin.frontend.ExtSources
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
    fun stubsFor(case: String, sources: List<Path>): List<Path> {
        val texts = sources.map { Files.readString(it) }
        val exts = texts.flatMap { ExtSources.usedBy(it) }.distinct().sorted()
        val extFiles = ExtSources.sources().filter { it.name in exts }
        val packages = (texts.flatMap { importedPackages(it) } + extFiles.flatMap { it.goPackages }).distinct().sorted()
        if (packages.isEmpty()) return emptyList()
        synchronized(lock) {
            val module = moduleDir ?: workDir.resolve("module")
            Files.createDirectories(module)
            val goMod = module.resolve("go.mod")
            // the scratch module of loose sources is ours: rewrite it when the `go` line moved (P-50), a project's go.mod (moduleDir) is never touched
            val scratch = "module goldencase\n\ngo 1.26\n"
            if (!Files.isRegularFile(goMod) || (moduleDir == null && Files.readString(goMod) != scratch)) Files.writeString(goMod, scratch)
            val cache = BindingCache(workDir.resolve("cache"), BindRunner(binary = bindBinary(), env = env, tags = tags), { BindingCache.goToolchainVersion(env) }, log = cacheLog, env = env, tags = tags)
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
            val outDir = workDir.resolve("bindings").resolve(case)
            val stubs = StubGenerator.generate(json, outDir, nonNull) { w -> if (shownWarnings.add(w)) log(w) }
            return stubs + writeExtensions(outDir, extFiles)
        }
    }

    /** Writes [files] below `<outDir>/gokotlin-ext/` (stale ones removed; the IDE reads the directory as a source root next to `go/`) and returns them, sorted. */
    private fun writeExtensions(outDir: Path, files: List<ExtSources.Source>): List<Path> {
        val root = outDir.resolve("gokotlin-ext")
        if (Files.isDirectory(root)) Files.walk(root).use { s -> s.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) } }
        return files.map { f ->
            val target = root.resolve(f.path)
            Files.createDirectories(target.parent)
            Files.writeString(target, f.text)
            target
        }.sorted()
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
     * relative to [root] when given): the path must be a standard package or a package of a module of `go.mod`. The package is not bound.
     */
    fun blankImportProblems(sources: List<Path>, root: Path?): List<String> {
        val problems = ArrayList<String>()
        for (source in sources) {
            val shown = (if (root != null && source.toAbsolutePath().startsWith(root.toAbsolutePath())) root.toAbsolutePath().relativize(source.toAbsolutePath()) else source).toString().replace('\\', '/')
            Files.readAllLines(source).forEachIndexed { i, line ->
                val m = BLANK_IMPORT.find(line) ?: return@forEachIndexed
                val path = m.groupValues[1]
                val known = path in standardPackages() || moduleDir?.let { go(it, "go", "list", *tagFlag(), path).exit == 0 } == true
                if (!known) problems += "$shown:${i + 1}:${m.range.first + 1}: error: @GoBlankImport(\"$path\"): not a Go package of the standard library or of a module in go.mod"
            }
        }
        return problems
    }

    /** The Go import paths named by the `import go.<path>` lines of [source]; a package that is not part of the standard library is a failure (offline cases). */
    fun importedPackages(source: String): List<String> =
        (IMPORT.findAll(source).mapNotNull { m -> resolve(m.groupValues[1].split('.')) } + qualifiedPackages(source)).toList()

    /**
     * P-60: the packages that a fully qualified name `go.compress.gzip.newReader(f)` in the body reaches without an import: the longest prefix of the dotted path that names a bound
     * package. Only standard packages and modules of `go.mod` count, so a stray `go.mod` in a string binds nothing. Import lines are scanned by [IMPORT].
     */
    private fun qualifiedPackages(source: String): Sequence<String> =
        source.lineSequence().filter { !it.trimStart().startsWith("import ") }
            .flatMap { line -> QUALIFIED.findAll(line).mapNotNull { m -> resolve(m.groupValues[1].split('.')) } }

    private fun resolve(segments: List<String>): String? {
        val std = standardPackages()
        for (n in segments.size downTo 1) {
            val candidate = segments.take(n).joinToString("/")
            if (candidate in std) return candidate
        }
        return requiredModule(segments)
    }

    /**
     * `[github, com, google, uuid]` -> `github.com/google/uuid` when a required module is named so (the longest module wins, the rest is the path below it).
     * The Kotlin name is the sanitized one of the stub package ([NameMapper.kotlinPackage]): `github.com/gin-gonic/gin` is `github.com.gin_gonic.gin`.
     */
    private fun requiredModule(segments: List<String>): String? {
        val dir = moduleDir ?: return null
        val dotted = segments.joinToString(".")
        fun dottedOf(path: String) = path.split('/').joinToString(".") { seg -> seg.split('.').joinToString(".") { NameMapper.sanitize(it) } }
        val module = modules(dir).filter { dotted == dottedOf(it) || dotted.startsWith(dottedOf(it) + ".") }.maxByOrNull { it.length } ?: return null
        val rest = dotted.removePrefix(dottedOf(module)).removePrefix(".")
        // the segments below the module are directories, the last ones may be a type or function of the package (`.UUID`): the longest existing package wins
        val parts = if (rest.isEmpty()) emptyList() else rest.split('.')
        for (n in parts.size downTo 1) {
            val candidate = (listOf(module) + parts.take(n)).joinToString("/")
            if (go(dir, "go", "list", *tagFlag(), candidate).exit == 0) return candidate
        }
        if (parts.isNotEmpty()) {
            // a directory with a character that the Kotlin name replaced (`foo-bar` is `foo_bar`): match the packages of the module by their Kotlin name
            val packages = go(dir, "go", "list", "-e", *tagFlag(), "$module/...").stdout.lines().filter { it.isNotBlank() }
            for (n in parts.size downTo 1) {
                val wanted = dottedOf(module) + "." + parts.take(n).joinToString(".")
                packages.firstOrNull { dottedOf(it) == wanted }?.let { return it }
            }
        }
        return module
    }

    private var requiredModules: List<String>? = null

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

    private companion object {
        val BLANK_IMPORT = Regex("""^\s*@file:GoBlankImport\(\s*"([^"]*)"\s*\)""")
        val IMPORT = Regex("""^import\s+go\.([\w.`]+?)(?:\.\*)?(?:\s+as\s+[\w`]+)?\s*$""", RegexOption.MULTILINE)
        val QUALIFIED = Regex("""(?<![\w.`])go\.((?:[\w`]+\.)*[\w`]+)""")
    }
}
