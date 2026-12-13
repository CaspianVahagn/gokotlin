import go.os.getenv
import go.path.filepath.base
import go.path.filepath.join

/**
 * The hidden commands of the native binding, for the tests outside the launcher: not in the command table, so the usage is unchanged. P-253: `source-names` (cli's
 * NativeSourceScanTest holds the scan and the JVM's `SourceNames` together) and `bind-stubs`; P-260 (the JVM binder is gone): `bind-stubs` gives the golden runner and the
 * driver tests the stubs of loose sources, `stub-gen` runs the stub generator alone (compiler/driver/.../stubgen/StubGeneratorTest.kt).
 */

/** One line per name and file annotation of a source as [scanSource] reads it; the strings as the hex of their UTF-8 bytes (`SourceNames` of the JVM prints the same). */
fun sourceScanLines(text: String): List<String> {
    val scan = scanSource(text)
    val out = ArrayList<String>()
    for (n in scan.imports) out.add("import ${n.names.joinToString(".")} ${n.line}:${n.column} alias=${n.alias ?: "-"} all=${n.allUnder}")
    for (n in scan.qualified) out.add("qualified ${n.names.joinToString(".")} ${n.line}:${n.column}")
    for (a in scan.fileAnnotations) {
        val args = a.arguments.joinToString(" ") { "${it.name ?: "-"}=${if (it.string == null) "-" else hex(it.string.encodeToByteArray())}" }
        out.add("annotation ${a.type.joinToString(".")} ${a.line}:${a.column} $args".trimEnd())
    }
    return out
}

/** `gokt source-names <file.kt>...`: `file <path>` and the [sourceScanLines] of each file. */
fun sourceNamesCommand(files: List<String>): Int {
    for (f in files) {
        println("file $f")
        for (line in sourceScanLines(readText(f))) println(line)
    }
    return 0
}

/**
 * `gokt bind-stubs --dir <module> --out <dir> [--cache <dir>] [--work <dir>] [--classpath <cp>] [--transitive] [--extra a,b] [--non-null a,b] [--tags a,b] <file.kt>...`: the stubs
 * of the files written below `--out` as a build writes them, the written files on stdout (one per line), the messages on stderr. The binder from `GOKT_BIND` / `GOKT_BIND_DIR`.
 */
fun bindStubsCommand(args: List<String>): Int {
    val values = HashMap<String, String>()
    val files = ArrayList<String>()
    var transitive = false
    var i = 0
    while (i < args.size) {
        val a = args[i++]
        if (a == "--transitive") {
            transitive = true
        } else if (a.startsWith("--")) {
            if (i >= args.size) {
                note("$a needs a value")
                return 2
            }
            values[a] = args[i++]
        } else {
            files.add(absolute(a))
        }
    }
    val dir = values["--dir"]
    val out = values["--out"]
    if (dir == null || out == null) {
        note("usage: gokt bind-stubs --dir <module> --out <dir> [options] <file.kt>...")
        return 2
    }
    fun list(key: String): List<String> = (values[key] ?: "").split(",").filter { it.isNotEmpty() }
    val root = absolute(dir)
    val work = absolute(values["--work"] ?: go.path.filepath.join(root, "build", "gokt"))
    val binder = GoBinder(
        root, work, absolute(values["--cache"] ?: go.path.filepath.join(work, "cache")), transitive, list("--extra"), list("--tags"), list("--non-null"), emptyList(),
        goToolchainVersion(), extSourcesOf(values["--classpath"] ?: getenv("GOKT_EXT_CLASSPATH")), { line -> eprintln(line) },
    )
    try {
        for (f in binder.stubsFor(binder.request(files), absolute(out))) println(f)
    } catch (e: BinderUnknown) {
        note(e.message ?: "the bind module is unknown")
        return 1
    } catch (e: BindProblem) {
        note("cannot bind the Go packages: ${e.message}")
        return 1
    }
    return 0
}

/**
 * P-260: `gokt stub-gen --out <dir> [--non-null a,b] [--qualifiers a,b] <bind.json>...`: the stubs of bind JSON files below `--out` as a build writes them (`go/<path>.kt`, an
 * unchanged file not written again, stale ones of `<out>/go` removed, P-188), with the stub generator alone: no `go list`, no `gokt-bind`, no cache. `--qualifiers` (P-303):
 * the import paths that a source would import as a qualifier ([BindRequest.qualifiers]). The files are read in the order of their names, as the binding cache returns them.
 * stdout: `warning <text>` per `bind.nonNull` warning, then `file <path>` per stub, sorted by path. A bind file that cannot be read is `gokt: <message>` and exit 1.
 */
fun stubGenCommand(args: List<String>): Int {
    var out: String? = null
    var nonNull: List<String> = emptyList()
    var qualifiers: List<String> = emptyList()
    val files = ArrayList<String>()
    var i = 0
    while (i < args.size) {
        val a = args[i++]
        if (a == "--out" || a == "--non-null" || a == "--qualifiers") {
            if (i >= args.size) {
                note("$a needs a value")
                return 2
            }
            val v = args[i++]
            if (a == "--out") out = absolute(v) else if (a == "--non-null") nonNull = v.split(",").filter { it.isNotEmpty() } else qualifiers = v.split(",").filter { it.isNotEmpty() }
        } else if (a.startsWith("--")) {
            note("unknown option $a")
            return 2
        } else {
            files.add(absolute(a))
        }
    }
    val dir = out
    if (dir == null) {
        note("usage: gokt stub-gen --out <dir> [--non-null a,b] [--qualifiers a,b] <bind.json>...")
        return 2
    }
    val packages = try {
        files.sortedBy { base(it) }.map { parseBindPackage(readText(it)) }
    } catch (e: StubGenException) {
        note(e.message ?: "bind JSON")
        return 1
    }
    val warnings = ArrayList<String>()
    val stubs = generateStubs(packages, nonNull, qualifiers.distinct().sorted()) { w -> warnings.add(w) }
    val written = ArrayList<String>()
    for (f in stubs) {
        val target = join(dir, f.path)
        writeIfChanged(target, f.text)
        written.add(target)
    }
    pruneTree(join(dir, "go"), written, true)
    for (w in warnings) println("warning $w")
    for (f in written.sorted()) println("file $f")
    return 0
}
