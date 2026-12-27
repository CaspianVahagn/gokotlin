import go.os.removeAll
import go.path.filepath.join

/** What a plain `clean` keeps below `build/gokt`: the built `gokt-bind` (`gokt-bind` by the CLI, `bin/` by the Gradle plugin) and the binding cache. */
private val KEPT = listOf("gokt-bind", "gokt-api", "bin", "cache")

/** `gokt clean [--all]` (P-03; also `gokt-jvm clean`, P-252d). Returns the exit code. */
fun clean(cwd: String, all: Boolean): Int {
    val root = findProjectRoot(cwd)
    if (root == null) {
        note(projectWithoutGoMod(cwd) ?: "no go.mod found in $cwd or any parent directory: run gokt inside a Go module (go mod init <module>)")
        return 1
    }
    announceRoot(root, cwd)
    val gen = join(root, "gen")
    val work = join(root, "build", "gokt")
    val removed = mutableListOf<String>()
    // P-761: not under a command that is building or testing
    val lock = if (exists(gen) || isDirectory(work)) lockProject(root) else null
    if (exists(gen)) {
        removeAll(gen)
        removed.add("gen")
    }
    if (isDirectory(work)) {
        val entries = listNames(work)
        for (e in entries) {
            if (!all && e in KEPT) continue
            removeAll(join(work, e))
            removed.add(join("build", "gokt", e))
        }
        if (all || entries.all { it !in KEPT }) removeAll(work)
    }
    lock?.release()
    println(if (removed.isEmpty()) "gokt: nothing to clean" else "gokt: removed ${removed.joinToString(", ")}")
    return 0
}
