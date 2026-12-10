package gokotlin.cli

import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/** `gokt clean` (P-03). */
object Clean {
    /** What a plain `clean` keeps below `build/gokt`: the built `gokt-bind` (`gokt-bind` by the CLI, `bin/` by the Gradle plugin) and the binding cache. */
    private val KEPT = setOf("gokt-bind", "gokt-api", "bin", "cache")

    /**
     * Removes `gen/` and the work directory `build/gokt` of the project that contains [cwd]; with [all] also the `gokt-bind` binary and the binding cache (otherwise they stay:
     * building `gokt-bind` costs seconds and `go install` may be offline). Kotlin sources, `go.mod` and everything else in `build/` stay. Returns the exit code.
     */
    fun run(cwd: Path, all: Boolean, out: PrintStream = System.out, err: PrintStream = System.err, env: Map<String, String> = System.getenv()): Int {
        val root = try { ProjectLayout.findRoot(cwd) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 }
        ProjectLayout.announceRoot(root, cwd, env, err)
        val gen = root.resolve("gen")
        val work = root.resolve("build/gokt")
        val removed = ArrayList<String>()
        if (Files.exists(gen)) { gen.toFile().deleteRecursively(); removed += "gen" }
        if (Files.isDirectory(work)) {
            val entries = Files.list(work).use { s -> s.sorted().toList() }
            for (e in entries) {
                if (!all && e.fileName.toString() in KEPT) continue
                e.toFile().deleteRecursively()
                removed += root.relativize(e).toString()
            }
            if (all || entries.all { it.fileName.toString() !in KEPT }) Files.deleteIfExists(work)
        }
        out.println(if (removed.isEmpty()) "gokt: nothing to clean" else "gokt: removed ${removed.joinToString(", ")}")
        return 0
    }
}
