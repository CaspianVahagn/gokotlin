package gokotlin.tests

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

/**
 * One golden case (spec 07). A single-file case is `<root>/<name>.kt` with `<root>/<name>.<suffix>` siblings;
 * a directory case is `<root>/<name>/` holding its `.kt` files and `<name>.<suffix>` files at its root.
 * Expected generated Go for a generated `X.go` is `X.go` next to the sources (single file: `<name>.go`).
 */
class Case(val name: String, val dir: Path, val sources: List<Path>) {
    /** `<dir>/<name>.<suffix>` when it exists. */
    fun file(suffix: String): Path? = dir.resolve("$name.$suffix").takeIf { Files.isRegularFile(it) }

    fun text(suffix: String): String? = file(suffix)?.let { Files.readString(it) }

    /**
     * Delve scripts (`*.dlv` with a sibling `<script>.dlv.expect`) of this case, sorted by name. A script belongs to the
     * case named in its first line `# case: <name>`, or else to the case with the same basename.
     */
    fun delveScripts(): List<Path> {
        val all = Files.list(dir).use { s -> s.toList() }.filter { it.extension == "dlv" }.sortedBy { it.name }
        return all.filter { script ->
            val head = Files.readAllLines(script).firstOrNull()?.trim().orEmpty()
            val target = if (head.startsWith("# case:")) head.removePrefix("# case:").trim() else script.nameWithoutExtension
            target == name
        }
    }

    companion object {
        /** All cases below [root], sorted by name (deterministic order). */
        fun discover(root: Path): List<Case> {
            if (!Files.isDirectory(root)) return emptyList()
            val entries = Files.list(root).use { s -> s.toList() }.sortedBy { it.name }
            val cases = ArrayList<Case>()
            for (e in entries) {
                if (e.isDirectory()) {
                    val kts = Files.list(e).use { s -> s.toList() }.filter { it.extension == "kt" }.sortedBy { it.name }
                    if (kts.isNotEmpty()) cases += Case(e.name, e, kts)
                } else if (e.extension == "kt") {
                    cases += Case(e.nameWithoutExtension, root, listOf(e))
                }
            }
            return cases.sortedBy { it.name }
        }
    }
}

/** What a case run ended in. */
enum class Status { PASS, FAIL, SKIP }

/** The FAIL kinds of the flowchart in spec 07. */
enum class FailKind(val label: String) {
    COMPILE("compile"),
    DIAG_DIFF("diag diff"),
    GOFMT("gofmt"),
    VET("vet"),
    /** Not in the flowchart: a `//line` that points past the end of its source ([LineDirectives], P-732). */
    LINE("line directive"),
    GOLDEN_DIFF("golden diff"),
    RUNTIME("runtime"),
    TRACE("trace"),
    STDOUT_DIFF("stdout diff"),
    DELVE("delve"),
    /** Not in the flowchart: Go's escape analysis disagrees with `<case>.escape` (P-331). */
    ESCAPE("escape"),
    /** Not in the flowchart: the library header of a `.header` case is missing, or the program does not analyse with it (P-198b). */
    HEADER("header"),
    /** Not in the flowchart: a SKIP turned into a FAIL by [StrictSkip] (P-05, CI). */
    STRICT_SKIP("strict skip"),
}

class CaseResult(
    val name: String,
    val status: Status,
    /** Set for [Status.FAIL]. */
    val kind: FailKind?,
    /** Last stage reached ("compile", "diag", "gofmt", "vet", "golden", "run", "stdout", "skip"). */
    val stage: String,
    val detail: String = "",
)
