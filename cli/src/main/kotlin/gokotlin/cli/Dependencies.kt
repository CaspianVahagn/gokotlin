package gokotlin.cli

import gokotlin.driver.ConfigException
import gokotlin.driver.ProjectConfig
import gokotlin.driver.SourceFacts
import gokotlin.driver.stubgen.NameMapper
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeMap

/**
 * A gokotlin library of the dependency graph (P-145, ADR-0045): a gokotlin project without `fun main` whose Kotlin sources are compiled with the project that depends on it.
 * [name] is how messages and the build digest name it: `path: ../lib`, or `github.com/x/y@v1.2.3` for a Go module.
 */
class Library(
    val name: String,
    /** The Go module path of the library (the `module` line of its `go.mod`). */
    val module: String,
    /** The resolved version of a module dependency, null for a `path:` one. */
    val version: String?,
    /** The directory of the library project (where its `go.mod` and `gokt.yaml` are); for a module dependency a directory of the Go module cache (read-only). */
    val dir: Path,
    /** `source` of its `gokt.yaml`, resolved against [dir]. */
    val sourceDir: Path,
    /** The `.kt` files below [sourceDir], sorted. Its tests are not part of it. */
    val sources: List<Path>,
    /** The `require` lines of its `go.mod`: (module path, version, indirect). */
    val requires: List<Triple<String, String, Boolean>>,
    /** `bind.nonNull` of its `gokt.yaml` (P-160): the library's code is written against those non-null results, so the project's stubs declare them too. */
    val bindNonNull: List<String> = emptyList(),
    /** Its resources directory as a compile request names it (P-252a); null: [dir]`/src/main/resources`. */
    private val resources: Path? = null,
) {
    val isPath: Boolean get() = version == null

    /** Its `src/main/resources` (P-175): the `@GoEmbed` patterns of its sources are resolved here, and the matched files go next to its packages in the project's `gen/`. */
    val resourcesDir: Path get() = resources ?: dir.resolve(ProjectConfig.RESOURCES)
}

/** Downloads a Go module and says where it is: `go mod download -json m@v` (the module cache), or a stand-in in tests. */
fun interface ModuleFetcher {
    /** The directory of [module] at [version]; a [ProjectException] with the reason when it cannot be had. */
    fun fetch(module: String, version: String): Path
}

/**
 * The dependency graph of a project (P-145, ADR-0045 #1 to #3): `gokt.yaml` `dependencies:` of the project (the root), the `module:` entries of the libraries below them.
 *
 * - `path: <dir>`: a gokotlin project on disk, only honoured in the root project (like a Go `replace`); a `path:` entry inside a library is an error.
 * - `module: m@v`: fetched with `go mod download -json m@v` ([GoModDownload]); the module zip holds the Kotlin sources of the project. Versions are resolved with Go's minimal version
 *   selection over the whole graph: the highest version that anybody requires wins. A module that a `path:` dependency provides is that directory, whatever the versions say.
 * - A library is a project without `fun main`; its sources are the `source` directory of its own `gokt.yaml`.
 */
object Dependencies {
    /** The libraries of [root]: `path:` ones in the order of the file, then the module ones sorted by module path. */
    fun resolve(root: Path, config: ProjectConfig, fetcher: ModuleFetcher): List<Library> {
        if (config.dependencies.isEmpty()) return emptyList()
        val paths = ArrayList<Library>()
        val pathModules = HashMap<String, Library>() // lookups only
        val requested = ArrayList<Triple<String, String, String>>() // module, version, who asked
        for (d in config.dependencies) {
            if (d.path != null) {
                val lib = loadPath(root, d)
                pathModules[lib.module]?.let { throw ProjectException("gokt.yaml:${d.line}: ${lib.name} and ${it.name} are the same Go module ${lib.module}") }
                pathModules[lib.module] = lib
                paths += lib
            } else requested += Triple(d.module!!, d.version!!, "gokt.yaml:${d.line}")
        }
        // the module libraries of the graph are found as Go finds a build list: every requirement of every version that was read counts, the highest version of a module is the selected one
        val loaded = HashMap<Pair<String, String>, Library>() // (module, version) -> library; lookups only
        val selected = TreeMap<String, String>()
        val queue = ArrayDeque(requested)
        for (lib in paths) {
            val nested = readRequirements(lib)
            for (n in nested) queue += n
        }
        while (queue.isNotEmpty()) {
            val (module, version, by) = queue.removeFirst()
            if (module in pathModules) continue // a path dependency stands in for the module, as a Go replace does
            if ((module to version) !in loaded) {
                val lib = loadModule(module, version, by, fetcher)
                loaded[module to version] = lib
                for (n in readRequirements(lib)) queue += n
            }
            selected.merge(module, version) { a, b -> if (compareVersions(a, b) >= 0) a else b }
        }
        return paths + selected.map { (m, v) -> loaded.getValue(m to v) }
    }

    /** The `module:` entries of [lib]'s `gokt.yaml`; a `path:` entry is an error (ADR-0045 #3). */
    private fun readRequirements(lib: Library): List<Triple<String, String, String>> {
        val config = libraryConfig(lib.dir, lib.name)
        val out = ArrayList<Triple<String, String, String>>()
        for (d in config.dependencies) {
            if (d.path != null) {
                throw ProjectException(
                    "${lib.name}: gokt.yaml:${d.line}: 'path: ${d.path}' is not allowed in a dependency: path: entries are only honoured in the project that is built, like a Go replace. " +
                        "List the directory under dependencies: in the gokt.yaml of that project, or let the library require a module: version",
                )
            }
            out += Triple(d.module!!, d.version!!, lib.name)
        }
        return out
    }

    private fun libraryConfig(dir: Path, name: String): ProjectConfig =
        try { ProjectConfig.load(dir) } catch (e: ConfigException) { throw ProjectException("$name: ${e.message}") }

    private fun loadPath(root: Path, d: ProjectConfig.Dependency): Library {
        val name = d.toString()
        val dir = root.resolve(d.path!!).toAbsolutePath().normalize()
        if (!Files.isDirectory(dir)) throw ProjectException("gokt.yaml:${d.line}: $name: $dir is not a directory")
        return load(dir, name, null, "gokt.yaml:${d.line}: ")
    }

    private fun loadModule(module: String, version: String, by: String, fetcher: ModuleFetcher): Library {
        val dir = try { fetcher.fetch(module, version) } catch (e: ProjectException) { throw ProjectException("${e.message} (required by $by)") }
        val lib = load(dir.toAbsolutePath().normalize(), "$module@$version", version, "")
        if (lib.module != module) throw ProjectException("$module@$version declares the module path ${lib.module} in its go.mod (required by $by)")
        return lib
    }

    private fun load(dir: Path, name: String, version: String?, where: String): Library {
        val goMod = dir.resolve("go.mod")
        if (!Files.isRegularFile(goMod)) throw ProjectException("$where$name: $dir has no go.mod: a gokotlin library is a Go module (a gokotlin project)")
        val text = Files.readString(goMod)
        val module = moduleOf(text) ?: throw ProjectException("$where$name: $goMod has no module line")
        val config = libraryConfig(dir, name)
        val sourceDir = dir.resolve(config.source)
        if (!Files.isDirectory(sourceDir)) throw ProjectException("$where$name: no Kotlin sources: $sourceDir does not exist (source in its gokt.yaml is ${config.source})")
        val sources = Files.walk(sourceDir).use { s -> s.filter { it.toString().endsWith(".kt") && Files.isRegularFile(it) }.sorted().toList() }
        if (sources.isEmpty()) throw ProjectException("$where$name: no .kt files below $sourceDir")
        return Library(name, module, version, dir, sourceDir, sources, requirements(text), config.bindNonNull)
    }

    /** The `module` line of a `go.mod`. */
    fun moduleOf(goMod: String): String? =
        goMod.lineSequence().map { it.substringBefore("//").trim() }.firstOrNull { it.startsWith("module ") }?.removePrefix("module ")?.trim()?.trim('"')

    /** The `require` entries of a `go.mod` (module path, version, `// indirect`): single lines and blocks. */
    fun requirements(goMod: String): List<Triple<String, String, Boolean>> {
        val out = ArrayList<Triple<String, String, Boolean>>()
        var block = false
        for (raw in goMod.lines()) {
            val indirect = raw.substringAfter("//", "").trim().startsWith("indirect")
            val line = raw.substringBefore("//").trim()
            if (line.isEmpty()) continue
            if (block) {
                if (line == ")") { block = false; continue }
                line.split(Regex("\\s+")).takeIf { it.size >= 2 }?.let { out += Triple(it[0], it[1], indirect) }
                continue
            }
            val w = line.split(Regex("\\s+"))
            if (w[0] == "require" && w.size == 2 && w[1] == "(") block = true
            else if (w[0] == "require" && w.size >= 3) out += Triple(w[1], w[2], indirect)
        }
        return out
    }

    // ---- the Go module of the project

    private const val RT = "github.com/CaspianVahagn/gokotlin/rt"

    /** What [syncGoMod] wrote to `go.mod`: the requirements added or raised, `module@version` sorted; [indirect] those that every library lists as `// indirect`. */
    data class GoModSync(val direct: List<String>, val indirect: List<String>) {
        val changed: Boolean get() = direct.isNotEmpty() || indirect.isNotEmpty()
    }

    /** A requirement that the libraries put on the project: the highest [version] that one of them lists, [indirect] when every library that lists it marks it `// indirect`. */
    private class Wanted(val version: String, val indirect: Boolean)

    /**
     * The requirements of [libraries] that the project's `go.mod` ([goMod], its text) must hold: every `require` line of a library, `// indirect` ones included (P-238), except `rt` (the project
     * decides its version), another gokotlin library of the graph and a module that the project `replace`s. By module path, sorted.
     */
    private fun wanted(goMod: String, libraries: List<Library>): TreeMap<String, Wanted> {
        val replaced = Regex("""(?m)^\s*(?:replace\s+)?(\S+)(?:\s+\S+)?\s*=>""").findAll(goMod).map { it.groupValues[1] }.toSet()
        val libraryModules = libraries.map { it.module }.toSet()
        val wanted = TreeMap<String, Wanted>()
        for (lib in libraries) for ((m, v, indirect) in lib.requires) {
            if (m == RT || m in libraryModules || m in replaced) continue
            wanted.merge(m, Wanted(v, indirect)) { a, b -> Wanted(if (compareVersions(a.version, b.version) >= 0) a.version else b.version, a.indirect && b.indirect) }
        }
        return wanted
    }

    /**
     * ADR-0045 #5 (settled in P-145): the Go packages that a library imports are bound for the project like its own imports, so their modules must be in the `go.mod` of the project.
     * gokt writes the missing `require` lines: for every requirement of a library (not `rt`, whose version the project decides, and not another gokotlin library) that the project
     * does not require at that version or higher, the highest version of all libraries. P-238 (GK-059): the library's `// indirect` requirements count too. A gokotlin library's `go.mod` is
     * the build list it was compiled and tested with, and Go cannot tell which of its modules the library imports (its `import go.*` lines are Kotlin, `gen/` may be missing), so
     * `// indirect` there says little; without them the project selected older versions of the modules below the library's imports and bound other APIs than the library was written
     * against (`Unresolved reference 'newStyle'`). This is what Go does for a module the project requires: its whole `require` list takes part in the version selection.
     *
     * A module that the project lacks and that every library marks `// indirect` is appended as an `// indirect` line (go mod edit cannot mark one); a module that is new and direct in a
     * library, and every module whose version is raised, go through one `go mod edit -require=<m>@<v> ...` (it keeps the comment of an existing line). Nothing is written when `go.mod`
     * already holds them, so a second build changes nothing and runs no go command. A module that the project `replace`s is left alone. `go.sum` is [completeSums]'s.
     */
    fun syncGoMod(root: Path, libraries: List<Library>, env: Map<String, String>): GoModSync {
        if (libraries.isEmpty()) return GoModSync(emptyList(), emptyList())
        val goMod = root.resolve("go.mod")
        val text = Files.readString(goMod)
        val have = HashMap<String, String>() // lookups only
        for ((m, v, _) in requirements(text)) have[m] = v
        val missing = wanted(text, libraries).filter { (m, w) -> have[m]?.let { compareVersions(it, w.version) < 0 } ?: true }
        if (missing.isEmpty()) return GoModSync(emptyList(), emptyList())
        val append = missing.filter { (m, w) -> w.indirect && m !in have }
        val edit = missing.filter { (m, _) -> m !in append }
        if (edit.isNotEmpty()) {
            val r = GoModDownload.run(root, env, *(listOf("go", "mod", "edit") + edit.map { (m, w) -> "-require=$m@${w.version}" }).toTypedArray())
            if (r.first != 0) throw ProjectException("cannot add the requirements ${edit.entries.joinToString(", ") { (m, w) -> "$m@${w.version}" }} of the dependencies to go.mod: ${r.second.trim()}")
        }
        if (append.isNotEmpty()) {
            // after the go mod edit, so that the direct requirements join the project's and the indirect ones get a block of their own, as Go writes them
            val now = Files.readString(goMod)
            val block = append.entries.joinToString("", "\nrequire (\n", ")\n") { (m, w) -> "\t$m ${w.version} // indirect\n" }
            Files.writeString(goMod, (if (now.isEmpty() || now.endsWith("\n")) now else now + "\n") + block)
        }
        return GoModSync(
            missing.filter { (_, w) -> !w.indirect }.map { (m, w) -> "$m@${w.version}" },
            missing.filter { (_, w) -> w.indirect }.map { (m, w) -> "$m@${w.version}" },
        )
    }

    /**
     * P-238 (GK-080): the checksums of the libraries' Go modules, before any of their packages is named or bound. The binder loads packages with `go list`; with a `GOFLAGS` that
     * sets no `-mod` (`-buildvcs=false` in a container) that is Go's `-mod=readonly`, which stops at `missing go.sum entry`, and offline every build failed the same way with errors of
     * the binder and Kotlin errors after them. So when [force] (the project's `go.mod` was just written) or `go.sum` lacks a line for one of the modules ([sumsComplete]), gokt runs
     * `go mod download <module>...` for the modules that the libraries require (the versions that the project's build list selects): it fetches them into the Go module cache and,
     * with explicit modules, writes their `go.sum` lines (code and `go.mod`) and those of the `go.mod` files of the module graph. Chosen over `go list -mod=mod -deps <packages>`,
     * which needs the packages, and those are known only after the name resolution that itself loads packages; over `go get`, which may upgrade other modules and marks every new
     * module indirect. A project whose files are complete runs no go command here (the files are read).
     *
     * Returns true when it ran `go mod download`; a [ProjectException] of one line when that fails (offline and the modules are not in the Go module cache, a version that does not exist).
     */
    fun completeSums(root: Path, libraries: List<Library>, env: Map<String, String>, force: Boolean): Boolean {
        if (libraries.isEmpty()) return false
        val goMod = Files.readString(root.resolve("go.mod"))
        val modules = wanted(goMod, libraries).keys.toList()
        if (modules.isEmpty()) return false
        val sum = root.resolve("go.sum").let { if (Files.isRegularFile(it)) Files.readString(it) else "" }
        if (!force && sumsComplete(goMod, sum, modules)) return false
        val (code, out) = GoModDownload.run(root, env, *(listOf("go", "mod", "download") + modules).toTypedArray())
        if (code != 0) {
            val lines = out.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val why = (lines.firstOrNull()?.removePrefix("go: ") ?: "go mod download exited with $code") + when (lines.size) { 0, 1 -> ""; 2 -> " (and 1 more error)"; else -> " (and ${lines.size - 1} more errors)" }
            throw ProjectException("go.mod and go.sum are incomplete for the dependencies: go mod download failed: $why; build again when the Go proxy can be reached (offline, the modules must be in the Go module cache)")
        }
        return true
    }

    /**
     * Whether [goSum] (the text of `go.sum`) has, for each of [modules] at the version that [goMod] requires, the checksum of its `go.mod` and one of its code at that version or a higher
     * one (the build list may select a higher one, whose code is what Go loads). A module that [goMod] does not require counts as missing.
     */
    internal fun sumsComplete(goMod: String, goSum: String, modules: List<String>): Boolean {
        val listed = HashMap<String, String>() // lookups only
        for ((m, v, _) in requirements(goMod)) listed[m] = v
        val goModSums = HashSet<String>()
        val code = HashMap<String, MutableList<String>>() // lookups only
        for (line in goSum.lines()) {
            val f = line.trim().split(Regex("\\s+"))
            if (f.size < 3) continue
            if (f[1].endsWith("/go.mod")) goModSums += f[0] + " " + f[1].removeSuffix("/go.mod") else code.getOrPut(f[0]) { ArrayList() } += f[1]
        }
        return modules.all { m ->
            val v = listed[m] ?: return@all false
            "$m $v" in goModSums && code[m].orEmpty().any { compareVersions(it, v) >= 0 }
        }
    }

    /**
     * P-179 (GK-041): after the build wrote `gen/`, the `go.mod` and `go.sum` of a project with libraries are completed for the packages of `gen/`, so that a plain `go build ./gen/cmd/<program>`
     * (`-mod=readonly`, Go's default) works without `go mod tidy`. [syncGoMod] wrote only the libraries' own requirements and the binder's `go list` completes only what it loads; Go (1.17+, a pruned
     * module graph) needs every module that provides a package of the build in `go.mod` (`// indirect`) and its checksum in `go.sum`. This is the go command's own completion:
     * `go list -mod=mod -deps [-test] [-tags=...] ./gen/...`; nothing is written when both files are complete. Unlike `go mod tidy` it removes nothing and looks only at the packages that gokt generated
     * (with the build's tags; [tests]: their `_test.go` imports too).
     *
     * Returns null when it worked, else the reason for a warning: the `gen/` of the build is right, only `go build` will ask for `go mod tidy` (offline, `GOPROXY=off`, a module that is not in the Go module cache).
     */
    fun completeGoMod(root: Path, env: Map<String, String>, tests: Boolean, tags: List<String>): String? {
        if (!Files.isDirectory(root.resolve("gen"))) return null
        val cmd = listOf("go", "list", "-mod=mod", "-deps", "-f", "{{if false}}{{end}}") + (if (tests) listOf("-test") else emptyList()) + Gokt.tagArgs(tags) + listOf("./gen/...")
        val (code, out) = GoModDownload.run(root, env, *cmd.toTypedArray())
        if (code == 0) return null
        val why = out.lines().filter { it.isNotBlank() }.joinToString("\n  ").ifEmpty { "go list exited with $code" }
        val offline = env["GOPROXY"] == "off" || why.contains("GOPROXY=off") || listOf("dial tcp", "no such host", "i/o timeout", "connection refused", "network is unreachable").any { why.contains(it) }
        return "go.mod and go.sum could not be completed for the Go modules of the dependencies, so `go build` will ask for `go mod tidy` (gen/ itself is complete):\n  $why" +
            if (offline) "\n  (offline: the modules must be in the Go module cache; run `go mod tidy` or the build again when the Go proxy can be reached)" else ""
    }

    /** The file below `build/gokt` that lists the source directories of the libraries, one absolute path per line: the IDE model reads them as read-only source roots (docs/ide.md). */
    const val SOURCE_ROOTS_FILE = "dependencies.txt"

    /** Writes [SOURCE_ROOTS_FILE] for [layout] (removed when it has no libraries); only touched when its content changes. */
    fun writeSourceRoots(layout: ProjectLayout) {
        val file = layout.root.resolve("build/gokt").resolve(SOURCE_ROOTS_FILE)
        if (layout.libraries.isEmpty()) { Files.deleteIfExists(file); return }
        val text = layout.libraries.joinToString("") { it.sourceDir.toString() + "\n" }
        if (Files.isRegularFile(file) && Files.readString(file) == text) return
        Files.createDirectories(file.parent)
        Files.writeString(file, text)
    }

    // ---- boundary rules (ADR-0045 #5), independent of the compiler

    /**
     * The problems of the dependency boundary that need only the sources: a library with `fun main`, a Kotlin package declared in two of the project and its libraries, and a
     * `import go.<module>` of a Go module that is also a gokotlin dependency (two copies of its types otherwise). [appSources] are the files of the project (with its tests), [packageOf]
     * the Kotlin package of every file of the project and the libraries, [facts] what its parse holds (P-205: `fun main` and the `go.*` names from the tree, not from the
     * text), [rel] shows a file. Empty when all is fine.
     */
    fun boundaryProblems(
        libraries: List<Library>, appSources: List<Path>, packageOf: (Path) -> String, facts: (Path) -> SourceFacts, rel: (Path) -> String,
    ): List<String> {
        val problems = ArrayList<String>()
        for (lib in libraries) {
            lib.sources.firstOrNull { facts(it).declaresMain }?.let {
                problems += "${lib.name}: ${rel(it)} declares fun main: a dependency is a library, a project with a program cannot be one"
            }
        }
        // a Kotlin package in two of {project, libraries}
        val owners = TreeMap<String, ArrayList<Pair<String, Path>>>()
        for (f in appSources) owners.getOrPut(packageOf(f)) { ArrayList() }.let { l -> if (l.none { it.first == "the project" }) l += "the project" to f }
        for (lib in libraries) for (f in lib.sources) owners.getOrPut(packageOf(f)) { ArrayList() }.let { l -> if (l.none { it.first == lib.name }) l += lib.name to f }
        for ((pkg, where) in owners) if (where.size > 1) {
            problems += "the Kotlin package ${pkg.ifEmpty { "<default>" }} is declared in " + where.joinToString(" and in ") { (who, f) -> "$who (${rel(f)})" } +
                ": each Kotlin package must belong to one of the project and its dependencies (rename a package)"
        }
        // import go.<library module>
        val dotted = libraries.associateWith { dottedOf(it.module) }
        for (f in appSources + libraries.flatMap { it.sources }) {
            for (g in facts(f).goNames) {
                val name = g.path.joinToString(".")
                for ((lib, d) in dotted) if (name == d || name.startsWith("$d.")) {
                    problems += if (g.isImport) {
                        "${rel(f)}:${g.line}:${g.column}: error: 'import go.$name' is a Go import of ${lib.module}, which is a gokotlin dependency (${lib.name}): use its Kotlin API (import its Kotlin packages), a Go import would be a second copy of its types"
                    } else {
                        "${rel(f)}:${g.line}:${g.column}: error: 'go.$name' names a Go package of ${lib.module}, which is a gokotlin dependency (${lib.name}): use its Kotlin API (import its Kotlin packages), a Go name would be a second copy of its types"
                    }
                    break
                }
            }
        }
        return problems
    }

    /** `github.com/x/y-z` as the Kotlin name of its stub package: `github.com.x.y_z` ([NameMapper.sanitize] per dot-separated part, as `gokt-bind` stubs are named). */
    private fun dottedOf(module: String): String = module.split('/').joinToString(".") { seg -> seg.split('.').joinToString(".") { NameMapper.sanitize(it) } }

    // ---- versions

    /** Go's version order (semver, `v` prefix): numbers first, a pre-release is lower than the release, build metadata is ignored. Negative when [a] is lower than [b]. */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String): Pair<List<Long>, List<String>> {
            val core = v.removePrefix("v").substringBefore('+')
            val nums = core.substringBefore('-').split('.').map { it.toLongOrNull() ?: 0L }
            val pre = if ('-' in core) core.substringAfter('-').split('.') else emptyList()
            return nums to pre
        }
        val (na, pa) = parts(a)
        val (nb, pb) = parts(b)
        for (i in 0 until maxOf(na.size, nb.size)) {
            val c = (na.getOrElse(i) { 0L }).compareTo(nb.getOrElse(i) { 0L })
            if (c != 0) return c
        }
        if (pa.isEmpty() || pb.isEmpty()) return if (pa.isEmpty() && pb.isEmpty()) 0 else if (pa.isEmpty()) 1 else -1
        for (i in 0 until minOf(pa.size, pb.size)) {
            val x = pa[i]; val y = pb[i]
            val xn = x.toLongOrNull(); val yn = y.toLongOrNull()
            val c = when {
                xn != null && yn != null -> xn.compareTo(yn)
                xn != null -> -1
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (c != 0) return c
        }
        return pa.size.compareTo(pb.size)
    }
}

/** [ModuleFetcher] through `go mod download -json <module>@<version>` run in the project directory, so that `GOPROXY`, `GOFLAGS`, `GONOSUMDB`, `GOMODCACHE` and the checksum database of the user apply. */
class GoModDownload(private val root: Path, private val env: Map<String, String>) : ModuleFetcher {
    override fun fetch(module: String, version: String): Path {
        val (code, out) = run(root, env, "go", "mod", "download", "-json", "$module@$version")
        val dir = JSON_DIR.find(out)?.groupValues?.get(1)?.let(::unescape)
        val error = JSON_ERROR.find(out)?.groupValues?.get(1)?.let(::unescape)
        if (code != 0 || error != null || dir.isNullOrEmpty()) {
            val why = error ?: out.trim().ifEmpty { "go mod download exited with $code" }
            throw ProjectException("cannot fetch the dependency $module@$version: $why" + if (isNetwork(why)) "\n  (the Go proxy cannot be reached: the module must be in the Go module cache, or set GOPROXY / GOFLAGS=-mod=mod)" else "")
        }
        return Path.of(dir)
    }

    companion object {
        private val JSON_DIR = Regex(""""Dir":\s*"((?:[^"\\]|\\.)*)"""")
        private val JSON_ERROR = Regex(""""Error":\s*"((?:[^"\\]|\\.)*)"""")

        private fun isNetwork(s: String) = listOf("dial tcp", "no such host", "i/o timeout", "connection refused", "Temporary failure in name resolution", "network is unreachable").any { s.contains(it) }

        private fun unescape(s: String): String {
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (val n = s[i + 1]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'u' -> if (i + 5 < s.length) { sb.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 } else sb.append('u')
                        else -> sb.append(n)
                    }
                    i += 2
                } else { sb.append(c); i++ }
            }
            return sb.toString()
        }

        /** Runs [cmd] in [dir] with [env] (`GOWORK=off`, `GOFLAGS=-mod=mod` unless set); (exit code, stdout and stderr). */
        fun run(dir: Path, env: Map<String, String>, vararg cmd: String): Pair<Int, String> {
            // the environment of the request (a warm compiler serves several projects, P-49), and `go` found on its PATH
            val program = if (cmd[0].contains('/')) cmd[0] else env["PATH"].orEmpty().split(java.io.File.pathSeparator).filter { it.isNotBlank() }
                .map { java.io.File(it, cmd[0]) }.firstOrNull { it.isFile && it.canExecute() }?.path ?: cmd[0]
            val pb = ProcessBuilder(listOf(program) + cmd.drop(1)).directory(dir.toFile())
            pb.environment().clear(); pb.environment().putAll(env)
            pb.environment()["GOWORK"] = "off"
            pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
            return try {
                val p = pb.start()
                p.outputStream.close()
                var err = ""
                val errReader = Thread { err = p.errorStream.readBytes().toString(Charsets.UTF_8) }.also { it.isDaemon = true; it.start() }
                val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
                val code = p.waitFor()
                errReader.join()
                code to (out + err)
            } catch (e: java.io.IOException) {
                127 to "cannot run ${cmd[0]}: ${e.message}. Is Go installed and on PATH?"
            }
        }
    }
}
