import go.os.getenv

/**
 * P-253: the hidden commands that hold the native binding to the JVM's while both exist (NativeSourceScanTest, NativeStubsTest of cli/src/test): not in the command table, so the
 * usage is unchanged.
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
