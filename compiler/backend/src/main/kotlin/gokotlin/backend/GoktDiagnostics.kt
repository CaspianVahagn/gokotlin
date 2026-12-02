package gokotlin.backend

/** A gokotlin-specific error (or, with [warning], a warning that does not stop the build) with a 1-based `.kt` position (never an exception, see CLAUDE.md conventions). */
data class GoktDiagnostic(val file: String?, val line: Int, val col: Int, val message: String, val warning: Boolean = false) {
    /** `file.kt:3:5: error: message`, the same shape as the frontend diagnostics. */
    fun render(): String {
        val where = if (file == null) "" else if (line > 0) "$file:$line:$col: " else "$file: "
        return "${where}${if (warning) "warning" else "error"}: $message"
    }

    override fun toString(): String = render()
}

/** Collects diagnostics in report order; codegen keeps going so that one run reports every unsupported construct. */
class GoktDiagnostics {
    private val items = ArrayList<GoktDiagnostic>()
    val all: List<GoktDiagnostic> get() = items
    val hasErrors: Boolean get() = items.any { !it.warning }

    fun report(d: GoktDiagnostic) {
        items += d
    }
}
