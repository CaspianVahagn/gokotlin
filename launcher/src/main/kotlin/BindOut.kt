import go.path.filepath.base
import go.path.filepath.evalSymlinksResult
import go.path.filepath.join

/**
 * P-682 (ADR-0067): `gokt bind --out <dir>`: what the IDE reads of a project, written to a directory outside it, and nothing into the project. In [BindOut.dir]:
 *
 * - `bindings/` (the stubs and `gokotlin-ext/`), `stdlib/` (the stdlib sources of the toolchain), `dependencies.txt` (the source directories of the libraries, absent without them)
 * - `sources.txt`: the project's own source directories, `<kind><tab><path>` a line ([sourcesText]); written last, so it exists once a run succeeded
 * - `module/`: the copies of `go.mod` and `go.sum` that the Go commands read and write instead of the project's ([ModuleCopy])
 * - `cache/` and, with `GOKT_BIND_DIR`, the built `gokt-bind`; [BIND_OUT_MARK] says whose directory it is
 */
const val BIND_OUT_MARK = "gokt-bind.txt"

private const val MARK_START = "Written by gokt bind --out"

/** Where a `gokt bind` writes and which `go.mod` its Go commands use: [dir] and its copy of the module. */
class BindOut(val dir: String, val module: ModuleCopy)

/** [path] with its symbolic links resolved, also when its last segments do not exist yet. */
fun physicalPath(path: String): String {
    val real = evalSymlinksResult(path).getOrNull()
    if (real != null) return real
    val up = parentOf(path)
    return if (up == path) path else join(physicalPath(up), base(path))
}

/**
 * The directory of `--out` ([out], absolute) for the project at [root], created and marked. Refused: a directory in the project or around it, and one that holds files which no
 * `gokt bind --out` wrote (stale files below `stdlib/` and `bindings/` are removed, so a directory of the user must not be taken for ours).
 */
fun openBindOut(root: String, out: String): BindOut {
    val dir = physicalPath(out)
    val project = physicalPath(root)
    if (isAtOrBelow(dir, project) || isAtOrBelow(project, dir)) throw GoktException("--out $out must be a directory outside the project $root (without --out the stubs go to build/gokt/bindings)", 2)
    if (exists(dir) && !isDirectory(dir)) throw GoktException("--out $out is not a directory")
    val mark = join(dir, BIND_OUT_MARK)
    if (listNames(dir).isNotEmpty() && !(isRegularFile(mark) && readText(mark).startsWith(MARK_START))) {
        throw GoktException("--out $out is not empty and was not written by gokt bind --out: name a new or an empty directory")
    }
    writeIfChanged(mark, "$MARK_START for the project below. It can be deleted: the next run writes it again.\n$project\n")
    return BindOut(dir, ModuleCopy(root, join(dir, "module")))
}

/** `sources.txt`: the existing source directories of [project], real paths: `main` first, then `fixtures` and `test`. */
fun sourcesText(project: ResolvedProject): String {
    val dirs = listOf(Pair("main", project.config.source), Pair("fixtures", GoktYaml.TEST_FIXTURES), Pair("test", project.config.testSource))
    return dirs.map { Pair(it.first, join(project.root, it.second)) }.filter { isDirectory(it.second) }.joinToString("") { "${it.first}\t${it.second}\n" }
}

/** The stdlib sources of the toolchain on [classpath] below [dir], an unchanged file not written again, the files that the toolchain does not carry removed (as `goktStdlib` of the Gradle plugin). */
fun writeStdlib(classpath: String, dir: String) {
    val files = toolchainSources(classpath, "gokotlin-stdlib")
    if (files.isEmpty()) throw GoktException("the compiler's jars carry no stdlib sources (gokotlin-stdlib/index.txt)")
    val written = ArrayList<String>()
    for (f in files) {
        val target = join(dir, f.path)
        writeIfChanged(target, f.text)
        written.add(target)
    }
    pruneTree(dir, written, false)
}

/**
 * The copies of the project's `go.mod` and `go.sum` below [dir]. The Go commands get them with `-modfile` (Go keeps the `go.sum` next to that file, and a relative `replace` still
 * starts at [root]), so what they add stays here. A copy is made again when `go.mod`, `go.sum` or `gokt.yaml` of the project changed, or what its libraries require; else it is
 * kept with its additions, so that an unchanged run downloads nothing.
 */
class ModuleCopy(val root: String, val dir: String) {
    val goMod: String = join(dir, "go.mod")
    private val goSum = join(dir, "go.sum")
    private val state = join(dir, "state.txt")
    private var project = ""
    private var libraries = ""

    /** The copies for this run, before the libraries are resolved. */
    fun open() {
        project = sha256Text(listOf("go.mod", "go.sum", GoktYaml.FILE).joinToString("\n") { fileDigest(join(root, it)) })
        val known = if (isRegularFile(state) && isRegularFile(goMod)) readText(state).lines() else emptyList()
        if (known.size >= 2 && known[0] == project) libraries = known[1] else copy("")
    }

    /** The copies once the [resolved] libraries are known: the additions for libraries that required something else are dropped. */
    fun settle(resolved: List<ResolvedLibrary>) {
        val wanted = sha256Text(wantedModules(readText(join(root, "go.mod")), resolved).joinToString("\n") { "${it.module} ${it.version} ${it.indirect}" })
        if (libraries == wanted) return
        if (libraries.isEmpty()) record(wanted) else copy(wanted)
    }

    private fun copy(wanted: String) {
        if (exists(state)) go.os.remove(state)
        ensureDir(dir)
        writeBytes(goMod, go.os.readFile(join(root, "go.mod")))
        val sum = join(root, "go.sum")
        if (isRegularFile(sum)) writeBytes(goSum, go.os.readFile(sum)) else if (exists(goSum)) go.os.remove(goSum)
        record(wanted)
    }

    private fun record(wanted: String) {
        libraries = wanted
        writeText(state, "$project\n$wanted\n")
    }

    /** What the Go commands had to add to the copies, as one line; null when the project's files are complete. */
    fun lacking(): String? {
        val ownMod = goModRequirements(readText(join(root, "go.mod"))).map { "${it.module} ${it.version}" }.toSet()
        val requirements = goModRequirements(readText(goMod)).count { "${it.module} ${it.version}" !in ownMod }
        val ownSum = lines(join(root, "go.sum")).toSet()
        val sums = lines(goSum).count { it !in ownSum }
        if (requirements == 0 && sums == 0) return null
        val parts = ArrayList<String>()
        if (requirements > 0) parts.add("go.mod lacks " + counted(requirements, "requirement"))
        if (sums > 0) parts.add("go.sum lacks " + counted(sums, "checksum"))
        return "${parts.joinToString(" and ")} that the bindings need: added to the copies in $dir, the project is not changed (gokt build in $root adds them there)"
    }

    private fun counted(n: Int, what: String): String = if (n == 1) "1 $what" else "$n ${what}s"

    private fun lines(file: String): List<String> = if (isRegularFile(file)) readText(file).lines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList()

    private fun fileDigest(file: String): String = if (isRegularFile(file)) sha256Hex(go.os.readFile(file)) else "none"
}

/** `GOFLAGS` for a Go command that uses [modFile] instead of the `go.mod` of its module: [flags] of the user first, so that `-mod=mod` and `-modfile` win (the last one of a flag counts). */
fun modFileGoFlags(flags: String, modFile: String): String {
    val flag = "-modfile=$modFile"
    // GOFLAGS is split at white space; a flag in quotes stays whole, nothing is unescaped in it
    val quoted = if (flag.none { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) flag
        else if (!flag.contains("'")) "'$flag'"
        else if (!flag.contains("\"")) "\"$flag\""
        else throw GoktException("--out: a path with a space and both kinds of quotes cannot be given to go: $modFile")
    return "$flags -mod=mod $quoted".trim()
}
