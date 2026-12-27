package gokotlin.driver

import gokotlin.backend.LibraryDemand
import gokotlin.backend.codegen.GoNaming
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.TreeMap
import java.util.TreeSet

/**
 * P-198e: one gokotlin library of a program build (ADR-0045 B'). [name] names it in messages (`path: ../lib`), [root] is its project directory (the base of its header and of
 * its `//line` paths), [sources] its Kotlin files (sorted; in a test build of the program a `path:` library's [fixtureSources] are among them, P-307), [resources] its
 * `src/main/resources` (`@GoEmbed`, P-175), [goktYaml] its `gokt.yaml` (null: none), [stubs] the binding stubs its compile sees ([StubClosure]), [dependsOn] the names of
 * the libraries it uses (its `dependencies:`, transitively; their headers are analysed with it).
 */
class LibraryInput(
    val name: String,
    val root: Path,
    val sources: List<Path>,
    val resources: Path?,
    val goktYaml: Path?,
    val stubs: List<Path>,
    val dependsOn: List<String> = emptyList(),
    val fixtureSources: Set<Path> = emptySet(),
)

/** What a program build with libraries did: the [result] as [Driver.compile] gives it, and the libraries whose library-mode compile ran ([compiled], cache misses), in order. */
class LibraryBuildResult(val result: CompileResult, val compiled: List<String>)

/**
 * P-198e (ADR-0045 B', amendment "Amended for P-198", rules 1-5): a program build whose libraries are compiled alone (library mode, [Driver.compileLibrary]) once per cache
 * key, kept in the library cache and copied into the program's `gen/`; the program is compiled against their headers ([Driver.compile] `libraryHeaders`). Replaces A's
 * generation of the libraries with the program (no fallback): a build that does not read the cache (`--no-cache`) runs the same steps and writes the same bytes.
 *
 * The order of a build:
 * 1. Each library in dependency order (a library before the ones that use it): its entry `libs/<key>/` of the [cache] for the [LibraryCache.key] of its inputs, the
 *    entries of the libraries it uses, and the demand on it; on a miss (or when the cache is not read) the library-mode compile writes header, Go and manifest into a
 *    temporary directory that is renamed into place.
 * 2. The program against the headers of all entries; its demand on each library ([CompileResult.demands]) plus the demands the libraries' compiles made on each other.
 * 3. When that demand is the one the entries were chosen for, the build is done; else steps 1-2 run again with it. The demand is computed from the declarations the
 *    program uses, whose names do not depend on the demand (P-198d rule 2), so it settles (the second round for a program whose libraries use no other), and the result does not depend on where the first round started.
 *    The first round starts from the demand of the last build ([memo]), so a program whose uses did not change compiles once. A library compile that fails for a helper
 *    the entry of a library it uses lacks adds that demand and starts the next round (one more round per level of a dependency chain); a remembered demand the
 *    library cannot serve starts again from none.
 * 4. The Go of every entry is copied into `gen/` with the program's import prefix and `//line` paths ([Relocate]); the other files of an entry (`@GoEmbed` copies) as they are.
 */
object LibraryBuild {
    /**
     * Compiles the program [sources] (with its [testSources] and [fixtureSources]) against [libraries]. [genRoot] is the program's `gen/` (the libraries' packages go to
     * `gen/<package path>`, imported below [importPrefix], `<module>/gen`); [packages] must agree. The other parameters are [Driver.compile]'s. [cache] is the library cache,
     * read when [readCache]; [compiler] identifies this compiler (with its stdlib); [tags] are the build's tags; [memo] keeps the last demand (null: none).
     */
    fun compile(
        sources: List<Path>, root: Path, genRoot: Path, importPrefix: String, packageName: String, packages: (String) -> PackageTarget, stubs: List<Path>, libraries: List<LibraryInput>,
        cache: Path, readCache: Boolean, compiler: String, tags: List<String>, memo: Path?, linePaths: LinePaths = LinePaths.RELATIVE, env: Map<String, String>? = null,
        testSources: Set<Path> = emptySet(), fixtureSources: Set<Path> = emptySet(), exportCheck: Boolean = false, resources: Path? = null, closedWorld: Boolean = false,
    ): LibraryBuildResult {
        val order = try { dependencyOrder(libraries) } catch (e: IllegalStateException) { return LibraryBuildResult(CompileResult(1, listOf("error: ${e.message}"), emptyList()), emptyList()) }
        val gofmt = Relocate.executable("gofmt", env)?.let(Relocate::fingerprint) ?: "none"
        val base = order.associate { it.name to LibraryCache.baseKey(it, compiler, gofmt, linePaths, tags) }
        val names = order.map { it.name }.toSet()
        var demand: Map<String, LibraryDemand> = LibraryCache.readMemo(memo).filterKeys { it in names }
        val compiled = ArrayList<String>()
        val rounds = 3 * order.size + 4 // two rounds settle at least one more level of the dependencies' demands, the program's last (the companions to start are known after the other helpers, P-654)
        var guessed = demand.values.any { !it.isEmpty } // the demand is the memo's, not yet one this build computed
        rounds@ for (round in 1..rounds) {
            val entries = LinkedHashMap<String, LibraryCache.Entry>()
            for (lib in order) {
                val deps = lib.dependsOn.map { entries.getValue(it) }
                val key = LibraryCache.fullKey(base.getValue(lib.name), deps, demand[lib.name] ?: LibraryDemand())
                val entry = (if (readCache) LibraryCache.read(cache, key) else null) ?: run {
                    compiled += lib.name
                    when (val made = LibraryCache.make(cache, key, lib, demand[lib.name] ?: LibraryDemand(), lib.dependsOn.zip(deps), linePaths, env)) {
                        is LibraryCache.Made.Failed -> {
                            // the library needs helpers of a library it uses that its entry lacks (a key struct of a dependency's class): that entry again, with them
                            val more = TreeMap(demand)
                            for ((dep, d) in made.demands) if (dep in lib.dependsOn && !d.isEmpty) more[dep] = more[dep]?.let { it + d } ?: d
                            if (more != demand && round < rounds) { demand = more; continue@rounds }
                            // a remembered demand may name what the library no longer has (a class renamed since): start again from no demand
                            if (guessed && round < rounds) { guessed = false; demand = emptyMap(); continue@rounds }
                            return LibraryBuildResult(UnlistedLibraryHint.add(made.result, lib, order), compiled)
                        }
                        is LibraryCache.Made.Ok -> made.entry
                    }
                }
                entries[lib.name] = entry
            }
            guessed = false
            val headers = LinkedHashMap<Path, String>()
            for ((name, e) in entries) for (h in e.headerFiles) headers[h] = name
            val program = Driver.compile(
                sources, genRoot, root, linePaths = linePaths, stubs = stubs, packageName = packageName, packages = packages, env = env, testSources = testSources,
                exportCheck = exportCheck, marksDir = genRoot, resources = resources, fixtureSources = fixtureSources, libraryHeaders = headers,
                libraryMarks = entries.values.flatMap { it.marks },
                // P-401 (ADR-0057, owner decision 2): only the program's compile has a closed world; each library is compiled as in dev (library mode is open), and its
                // types, which the program sees through the headers, are never closed
                closedWorld = closedWorld,
            )
            val next = TreeMap<String, LibraryDemand>()
            for ((lib, d) in program.demands) if (lib in names) next[lib] = d
            for (lib in order) for ((i, d) in entries.getValue(lib.name).demands) lib.dependsOn.getOrNull(i)?.let { dep -> next[dep] = next[dep]?.let { it + d } ?: d }
            val wanted = next.filterValues { !it.isEmpty }
            val had = demand.filterValues { !it.isEmpty }
            // a program that failed before its demand was known (no demand at all): its errors are the answer, another round would not change them
            if (wanted == had || (!program.ok && program.demands.isEmpty())) {
                val libraryLines = entries.flatMap { (name, e) -> e.diagnostics.map { "$name: $it" } }
                if (!program.ok) return LibraryBuildResult(CompileResult(program.exitCode, libraryLines + program.diagnostics, program.files, program.internalError, demands = program.demands), compiled)
                val copied = try {
                    copy(entries.values.toList(), order, genRoot, importPrefix, root, packages, cache, env)
                } catch (e: RelocateException) {
                    return LibraryBuildResult(CompileResult(2, libraryLines + program.diagnostics, program.files, "internal error: ${e.message}"), compiled)
                }
                LibraryCache.writeMemo(memo, wanted)
                return LibraryBuildResult(
                    CompileResult(0, libraryLines + program.diagnostics, program.files + copied.filter { it.toString().endsWith(".go") }, outputs = program.outputs + copied, demands = program.demands, apiMarks = program.apiMarks, closedWorld = program.closedWorld),
                    compiled,
                )
            }
            if (round == rounds) break
            demand = wanted
        }
        return LibraryBuildResult(CompileResult(2, emptyList(), emptyList(), "internal error: the demand of the program on its libraries did not settle after $rounds compiles (ADR-0045 P-198e)"), compiled)
    }

    /** [libraries] with every library after the ones it uses; an unknown name is ignored (a library the program does not have), a cycle is an error. */
    internal fun dependencyOrder(libraries: List<LibraryInput>): List<LibraryInput> {
        val byName = libraries.associateBy { it.name }
        val out = LinkedHashMap<String, LibraryInput>()
        val visiting = HashSet<String>() // lookups only
        fun visit(l: LibraryInput) {
            if (l.name in out) return
            check(visiting.add(l.name)) { "the libraries ${visiting.joinToString(", ")} use each other in a cycle; Go forbids import cycles" }
            for (d in l.dependsOn) byName[d]?.let(::visit)
            visiting.remove(l.name)
            out[l.name] = l
        }
        libraries.forEach(::visit)
        return out.values.map { l -> if (l.dependsOn.all { it in byName }) l else LibraryInput(l.name, l.root, l.sources, l.resources, l.goktYaml, l.stubs, l.dependsOn.filter { it in byName }, l.fixtureSources) }
    }

    /** Copies the files of [entries] into [genRoot]; the Go files through [Relocate]. Returns the targets. */
    private fun copy(entries: List<LibraryCache.Entry>, order: List<LibraryInput>, genRoot: Path, importPrefix: String, root: Path, packages: (String) -> PackageTarget, cache: Path, env: Map<String, String>?): List<Path> {
        val gen = genRoot.toAbsolutePath().normalize()
        val go = ArrayList<Relocate.File>()
        val targets = ArrayList<Path>()
        for ((entry, lib) in entries.zip(order)) {
            for (rel in entry.goFiles) {
                val dir = rel.substringBeforeLast('/', "")
                val target = packages(dir.replace('/', '.'))
                if (target.dir.toAbsolutePath().normalize() != gen.resolve(dir) || target.importPath != "$importPrefix/$dir") {
                    throw RelocateException("the program puts the library package ${dir.replace('/', '.')} into ${target.dir} (${target.importPath}), not gen/$dir ($importPrefix/$dir)")
                }
                go += Relocate.File(entry.gen.resolve(rel), gen.resolve(rel), lib.root)
                targets.add(gen.resolve(rel))
            }
            for (rel in entry.otherFiles) {
                OutputFiles.copy(entry.gen.resolve(rel), gen.resolve(rel))
                targets.add(gen.resolve(rel))
            }
        }
        Relocate.copy(go, importPrefix, root, cache, env)
        return targets
    }
}

/**
 * P-198e: the library cache below the shared `build/gokt/cache` of a workspace (ADR-0045 P-183): `libs/<key>/` holds `header/` (the header files below the library's root),
 * `gen/` (its Go below the placeholders of library mode, P-198d, the `@GoEmbed` copies, `.gokt-marks`), `key.txt` (what the key hashes, for a person) and `manifest`, the
 * list that makes an entry complete. Entries are written into a temporary directory and renamed into place, so builds that share the cache (two programs of a workspace,
 * Gradle `--parallel`) see all of an entry or none of it.
 *
 * The key ([baseKey], [fullKey]): the library's sources (path below its root and content), resources and `gokt.yaml`; the compiler; the `gofmt` that formats its Go; the
 * binding stubs its compile sees ([StubClosure]: their contents carry the binding closure keys, P-183); the build tags; the line policy (with the library's root for
 * absolute `//line` paths); the entries of the libraries it uses; the demand on it. Not the program: the program's module path and directories are applied by the copy.
 */
object LibraryCache {
    /** Bump when an entry or its key changes meaning. */
    const val FORMAT = 1

    /**
     * A complete entry: its directory, header files (absolute), Go files and other files below [gen] (relative, `/`), marks, the demands of the library on the ones it uses (by
     * their index in [LibraryInput.dependsOn], which the key fixes: the names are the program's) and its diagnostics (paths below the library's root).
     */
    class Entry(
        val key: String, val dir: Path, val headerFiles: List<Path>, val goFiles: List<String>, val otherFiles: List<String>, val marks: List<GoNaming.ApiMark>,
        val demands: Map<Int, LibraryDemand>, val diagnostics: List<String>,
    ) {
        val gen: Path get() = dir.resolve("gen")
    }

    sealed class Made {
        class Ok(val entry: Entry) : Made()
        /** [demands]: what the failed compile needed from the libraries it uses (by their names), as far as it got: a name their headers lack is an error of this compile. */
        class Failed(val result: CompileResult, val demands: Map<String, LibraryDemand> = emptyMap()) : Made()
    }

    /** The key text of [lib] without the parts that depend on other entries and on the demand. */
    fun baseKey(lib: LibraryInput, compiler: String, gofmt: String, linePaths: LinePaths, tags: List<String>): String = buildString {
        val root = lib.root.toAbsolutePath().normalize()
        append("gokotlin library cache ").append(FORMAT).append('\n')
        append("compiler ").append(sha256(compiler.toByteArray())).append('\n')
        append("gofmt ").append(gofmt).append('\n')
        append("lines ").append(linePaths.name.lowercase()).append(if (linePaths == LinePaths.ABSOLUTE) " $root" else "").append('\n')
        append("tags ").append(tags.sorted().joinToString(",")).append('\n')
        for (s in lib.sources.map { it.toAbsolutePath().normalize() }.sortedBy { rel(root, it) }) {
            append(if (s in lib.fixtureSources.map { it.toAbsolutePath().normalize() }) "fixture " else "source ").append(rel(root, s)).append('\t').append(sha256(Files.readAllBytes(s))).append('\n')
        }
        val res = lib.resources?.toAbsolutePath()?.normalize()
        if (res != null && Files.isDirectory(res)) {
            val files = Files.walk(res).use { w -> w.filter { Files.isRegularFile(it) }.toList() }.sortedBy { rel(res, it) }
            for (f in files) append("resource ").append(rel(res, f)).append('\t').append(sha256(Files.readAllBytes(f))).append('\n')
        }
        append("gokt.yaml ").append(lib.goktYaml?.takeIf { Files.isRegularFile(it) }?.let { sha256(Files.readAllBytes(it)) } ?: "none").append('\n')
        for (h in lib.stubs.map { sha256(Files.readAllBytes(it)) }.sorted()) append("stub ").append(h).append('\n')
    }

    /** The key of an entry: [base], the keys of the entries of the libraries it uses (in its order) and the [demand] on it; the hash names the directory. */
    fun fullKey(base: String, deps: List<Entry>, demand: LibraryDemand): String = buildString {
        append(base)
        for (d in deps) append("dependency ").append(d.key).append('\n')
        append("demand ").append(demandText(demand)).append('\n')
    }

    fun hash(key: String): String = sha256(key.toByteArray())

    /**
     * P-420: the cache root is a Go module of its own (`go.mod`, `module gokt-cache.invalid`), so that the package patterns of the project (`go test ./...`, `go vet ./...`, `go build ./...`,
     * the IDE) stop at it: the Go of an entry in `libs/` imports the placeholder path of library mode ([Driver.LIBRARY_IMPORT_PREFIX]) and does not build where it lies. Written with the
     * cache's first library entry and again when missing (a cache of 0.14.0). The binding cache in the same root holds JSON, and its Go runs (`gokt-bind`, the relocate tool) use
     * the project's or their own `go.mod`, so none of them is affected.
     */
    fun ensureRoot(cache: Path) {
        val mod = cache.resolve("go.mod")
        if (Files.isRegularFile(mod) || !Files.isDirectory(cache)) return
        try {
            Files.writeString(cache.resolve("README.txt"), "The gokt cache. go.mod makes this directory a Go module of its own, so that `go test ./...` and `go vet ./...` of the project do not compile the library output below libs/.\n")
            val tmp = Files.createTempFile(cache, "go.mod-", ".tmp")
            Files.writeString(tmp, "module gokt-cache.invalid\n\ngo 1.26\n")
            Files.move(tmp, mod, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) { /* read-only cache: the build does not depend on the marker */ }
    }

    /** The entry of [key] in [cache], or null when it is missing or incomplete (an incomplete one is removed). */
    fun read(cache: Path, key: String): Entry? {
        ensureRoot(cache)
        val dir = cache.resolve("libs").resolve(hash(key))
        val manifest = dir.resolve(MANIFEST)
        if (!Files.isRegularFile(manifest)) return null
        return try { parse(dir, hash(key), Files.readAllLines(manifest)) } catch (e: Exception) { null } ?: run { runCatching { dir.toFile().deleteRecursively() }; null }
    }

    /** Compiles [lib] in library mode for [demand] against the headers of [deps] (the libraries it uses, by name) and stores the entry of [key]. */
    fun make(cache: Path, key: String, lib: LibraryInput, demand: LibraryDemand, deps: List<Pair<String, Entry>>, linePaths: LinePaths, env: Map<String, String>?): Made {
        val libs = cache.resolve("libs")
        Files.createDirectories(libs)
        ensureRoot(cache)
        val tmp = Files.createTempDirectory(libs, "tmp-")
        try {
            val headers = LinkedHashMap<Path, String>()
            for ((name, d) in deps) for (h in d.headerFiles) headers[h] = name
            val r = Driver.compileLibrary(
                lib.sources, tmp.resolve("gen"), lib.root, demand, headerDir = tmp.resolve("header"), linePaths = linePaths, stubs = lib.stubs, env = env,
                resources = lib.resources, libraryHeaders = headers, fixtureSources = lib.fixtureSources, name = lib.name,
            )
            if (!r.ok) return Made.Failed(CompileResult(r.exitCode, r.diagnostics.map { "${lib.name}: $it" }, emptyList(), r.internalError?.let { "${lib.name}: $it" }), r.demands)
            val gen = tmp.resolve("gen")
            val files = if (Files.isDirectory(gen)) Files.walk(gen).use { w -> w.filter { Files.isRegularFile(it) }.toList() }.map { rel(gen, it) }.sorted() else emptyList()
            val text = StringBuilder("gokotlin library cache entry $FORMAT\n")
            text.append("key ").append(hash(key)).append('\n')
            for (h in r.headerFiles) text.append("header ").append(rel(tmp.resolve("header"), h)).append('\n')
            for (f in files) if (f != Driver.MARKS_FILE) text.append(if (f.endsWith(".go")) "go " else "file ").append(f).append('\n')
            for (m in r.apiMarks) text.append("mark ").append(enc(m.mark)).append(' ').append(enc(m.kotlinPackage)).append(' ').append(enc(m.name)).append('\n')
            // the demand on each library it uses, by the index of that library (the names are the program's, the entry is shared)
            for ((name, d) in r.demands) deps.indexOfFirst { it.first == name }.takeIf { it >= 0 }?.let { i -> text.append("demand ").append(i).append(' ').append(demandText(d)).append('\n') }
            for (line in r.diagnostics) text.append("diagnostic ").append(enc(line)).append('\n')
            text.append("end\n")
            Files.writeString(tmp.resolve("key.txt"), key)
            Files.writeString(tmp.resolve(MANIFEST), text) // last: an entry without it is not read
            val dir = libs.resolve(hash(key))
            // an entry that is there was not read (`--no-cache`, or incomplete): this compile's entry replaces it, so the build copies what it compiled itself; the old one is
            // renamed away first (a build that reads it at this moment may fail, never get other bytes: an entry of one key holds the same bytes)
            if (Files.exists(dir)) {
                val stale = Files.createTempDirectory(libs, "stale-")
                try { Files.move(dir, stale.resolve("e")) } catch (e: IOException) { /* gone already */ }
                stale.toFile().deleteRecursively()
            }
            try {
                Files.move(tmp, dir)
            } catch (e: IOException) {
                // another build stored the same entry in between
                if (!Files.isRegularFile(dir.resolve(MANIFEST))) throw e
            }
            val entry = read(cache, key) ?: return Made.Failed(CompileResult(2, emptyList(), emptyList(), "internal error: the library cache entry ${dir} cannot be read back"))
            return Made.Ok(entry)
        } finally {
            if (Files.exists(tmp)) tmp.toFile().deleteRecursively()
        }
    }

    private const val MANIFEST = "manifest"

    private fun parse(dir: Path, key: String, lines: List<String>): Entry? {
        if (lines.firstOrNull() != "gokotlin library cache entry $FORMAT" || lines.lastOrNull() != "end") return null
        val headers = ArrayList<Path>()
        val go = ArrayList<String>()
        val other = ArrayList<String>()
        val marks = ArrayList<GoNaming.ApiMark>()
        val demands = TreeMap<Int, LibraryDemand>()
        val diagnostics = ArrayList<String>()
        var sawKey = false
        for (line in lines.subList(1, lines.size - 1)) {
            val kind = line.substringBefore(' ')
            val rest = line.substringAfter(' ', "")
            when (kind) {
                "key" -> { if (rest != key) return null; sawKey = true }
                "header" -> headers.add(dir.resolve("header").resolve(rest).also { if (!Files.isRegularFile(it)) return null })
                "go" -> go += rest.also { if (!Files.isRegularFile(dir.resolve("gen").resolve(it))) return null }
                "file" -> other += rest.also { if (!Files.isRegularFile(dir.resolve("gen").resolve(it))) return null }
                "mark" -> rest.split(' ').takeIf { it.size == 3 }?.let { marks += GoNaming.ApiMark(dec(it[0]), dec(it[1]), dec(it[2])) } ?: return null
                "demand" -> { val p = rest.split(' ', limit = 2); if (p.size != 2) return null; demands[p[0].toIntOrNull() ?: return null] = parseDemand(p[1]) ?: return null }
                "diagnostic" -> diagnostics += dec(rest)
                else -> return null
            }
        }
        return if (sawKey) Entry(key, dir, headers, go, other, marks, demands, diagnostics) else null
    }

    /** A demand as one line: `keys=a,b;erased=;inline=;defaults=;starts=` (sorted sets, so equal demands give equal text). */
    fun demandText(d: LibraryDemand): String =
        "keys=${d.keyStructs.joinToString(",")};erased=${d.erasedInterfaces.joinToString(",")};inline=${d.inlineReferences.joinToString(",")};defaults=${d.defaultHelpers.joinToString(",")};starts=${d.companionStarts.joinToString(",")}"

    fun parseDemand(text: String): LibraryDemand? {
        val parts = text.split(';')
        if (parts.size != 5) return null
        fun set(i: Int, name: String): TreeSet<String>? {
            val p = parts[i]
            if (!p.startsWith("$name=")) return null
            return TreeSet(p.removePrefix("$name=").split(',').filter { it.isNotEmpty() })
        }
        return LibraryDemand(set(0, "keys") ?: return null, set(1, "erased") ?: return null, set(2, "inline") ?: return null, set(3, "defaults") ?: return null, set(4, "starts") ?: return null)
    }

    /** The demands of the last build of a program, by library name; empty when there is no readable memo. */
    fun readMemo(memo: Path?): Map<String, LibraryDemand> {
        if (memo == null || !Files.isRegularFile(memo)) return emptyMap()
        val out = TreeMap<String, LibraryDemand>()
        try {
            for (line in Files.readAllLines(memo)) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val p = line.split('\t')
                if (p.size != 2) return emptyMap()
                out[dec(p[0])] = parseDemand(p[1]) ?: return emptyMap()
            }
        } catch (e: Exception) {
            return emptyMap()
        }
        return out
    }

    /** Keeps [demands] for the next build (only a guess for its first round: a wrong or missing memo costs a round, never other bytes). A failure to write is ignored. */
    fun writeMemo(memo: Path?, demands: Map<String, LibraryDemand>) {
        if (memo == null) return
        val text = buildString {
            append("# gokotlin: the demand of this program on its libraries at the last build (P-198e), the first guess of the next one\n")
            for ((lib, d) in demands.toSortedMap()) append(enc(lib)).append('\t').append(demandText(d)).append('\n')
        }
        runCatching { OutputFiles.write(memo, text) }
    }

    private fun rel(base: Path, p: Path): String = base.toAbsolutePath().normalize().relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/')

    private fun enc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8)
    private fun dec(s: String): String = URLDecoder.decode(s, StandardCharsets.UTF_8)

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
