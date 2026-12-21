package gokotlin.intellij

import java.nio.file.Files
import java.nio.file.Path

/** What `goktSync` left behind that decides a re-import (P-436). */
data class GoktSyncSnapshot(val dependencies: String?, val sourceRootsExist: Boolean)

/**
 * P-436: the decisions of "run goktSync when go.mod, gokt.yaml or a go import changes", free of the IDE (GoktAutoSyncPlanTest).
 * Path and text work only; the listeners and the run are in [GoktAutoSync] and [GoktSyncRunner].
 */
object GoktAutoSyncPlan {
    /** The files whose change makes the stubs stale. */
    val triggerFiles = setOf("go.mod", "gokt.yaml")

    /** Output directories of the build and the tool: an event below one of them never triggers (goktSync writes there itself). */
    val ignoredSegments = setOf("build", "gen", ".gradle")

    /** Debounce of the trigger in milliseconds: a `go get` or a formatter writes several times, an edit session saves in bursts. */
    const val DEBOUNCE_MS = 1500

    /** The project directory a changed [path] belongs to when it is a `go.mod` / `gokt.yaml` outside the ignored directories, else null. [projectBase] bounds the ignore check. */
    fun triggerDir(path: String, projectBase: String?): String? {
        val p = path.replace('\\', '/')
        val slash = p.lastIndexOf('/')
        if (slash <= 0 || p.substring(slash + 1) !in triggerFiles) return null
        val dir = p.substring(0, slash)
        val rel = if (projectBase != null && (dir == projectBase || dir.startsWith("$projectBase/"))) dir.removePrefix(projectBase) else dir
        return if (rel.split('/').any { it in ignoredSegments }) null else dir
    }

    /** A Kotlin file below `src/` of its project directory ([relative] is the path relative to that directory). */
    fun isSourceFile(relative: String): Boolean = relative.replace('\\', '/').let { it.startsWith("src/") && it.endsWith(".kt") }

    private val importGo = Regex("^import\\s+go\\.")

    /** The normalised `import go.…` lines of a Kotlin source (comments and trailing `;` dropped, whitespace collapsed). */
    fun goImports(text: CharSequence): Set<String> = text.lineSequence()
        .map { it.trim() }
        .filter { importGo.containsMatchIn(it) }
        .map { it.substringBefore("//").trim().removeSuffix(";").trim().replace(Regex("\\s+"), " ") }
        .toSet()

    /** The set of go imports of a file changed; [before] null (never seen and unreadable) is no change, a file cannot trigger on a guess. */
    fun importsChanged(before: Set<String>?, after: Set<String>): Boolean = before != null && before != after

    /** A re-import (new source roots) is needed after a run: `dependencies.txt` changed, or the source roots appeared. A failed run never re-imports. */
    fun reimportNeeded(before: GoktSyncSnapshot, after: GoktSyncSnapshot, completed: Boolean): Boolean =
        completed && (before.dependencies != after.dependencies || (!before.sourceRootsExist && after.sourceRootsExist))

    fun snapshot(dir: Path): GoktSyncSnapshot {
        val deps = dir.resolve("build/gokt/dependencies.txt")
        return GoktSyncSnapshot(
            dependencies = if (Files.isRegularFile(deps)) runCatching { Files.readString(deps) }.getOrNull() else null,
            sourceRootsExist = GoktSyncPlan.sourceRootsExist(listOf(dir)),
        )
    }

    /** What the VFS refreshes after a run, relative to the project directory. */
    val refreshPaths = listOf("build/gokt/bindings", "build/gokt/stdlib", "build/gokt/dependencies.txt", "gen")
}

/**
 * The single-flight queue of one project directory: a change arms the debounce timer (again, while it waits), the timer starts at most one run, a change
 * during a run schedules exactly one more after it. A run that was itself followed by changes at most [maxChain] times in a row stops there, so a
 * `goktSync` that rewrites `go.mod` cannot loop; the next change that arrives while idle starts a new chain.
 */
class GoktSyncQueue(private val maxChain: Int = 2) {
    enum class State { IDLE, SCHEDULED, RUNNING }

    var state = State.IDLE
        private set
    private var pending = false
    private var chain = 0

    /** A relevant change. True: (re)arm the debounce timer. False: a run is in flight, the change is remembered for after it. */
    fun request(): Boolean = when (state) {
        State.IDLE -> { chain = 0; state = State.SCHEDULED; true }
        State.SCHEDULED -> true
        State.RUNNING -> { pending = true; false }
    }

    /** The timer fired. True: start the run now. */
    fun fire(): Boolean {
        if (state != State.SCHEDULED) return false
        state = State.RUNNING
        pending = false
        return true
    }

    /** The run could not start (another goktSync of the project is in flight): back to scheduled; the caller re-arms the timer. */
    fun busy() { if (state == State.RUNNING) state = State.SCHEDULED }

    /** The run ended. True: changes arrived meanwhile, one more run is scheduled (arm the timer). */
    fun finished(): Boolean {
        val again = pending && chain < maxChain
        pending = false
        if (again) { chain++; state = State.SCHEDULED } else state = State.IDLE
        return again
    }
}
