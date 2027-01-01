package gokotlin.backend

/** A gokotlin-specific error (or, with [warning], a warning that does not stop the build) with a 1-based `.kt` position (never an exception, see CLAUDE.md conventions). */
data class GoktDiagnostic(val file: String?, val line: Int, val col: Int, val message: String, val warning: Boolean = false) {
    /** P-870: the reason alone when [message] also names the call it was found in (`in a call of `mapOf`: ...`); null for any other. */
    var reasonInCall: String? = null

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

    /**
     * How many problems were found so far, also those that are not shown ([suppress], [withdraw]): codegen compares it before and after a construct to tell a construct
     * that failed with a diagnostic from one that failed silently. Never decreases.
     */
    var reports: Int = 0
        private set

    /** P-870: the type of `val m = mapOf<Nothing, Int>()` and the call that makes it have the same problem: on one line it is said once, as it was found first. */
    fun report(d: GoktDiagnostic) {
        reports++
        if (items.none { saysTheSame(it, d) || saysTheSame(d, it) }) items += d
    }

    private fun saysTheSame(inCall: GoktDiagnostic, other: GoktDiagnostic): Boolean =
        inCall.reasonInCall != null && other.reasonInCall == null && inCall.reasonInCall == other.message && inCall.line == other.line && inCall.file == other.file

    /** A problem that is not shown because a reported one is its cause (P-240: a use of a reported local class); it counts as reported. */
    fun suppress() {
        reports++
    }

    /** Takes back [d] (this very report, not an equal one) when a later report turned out to be its cause (P-240: the uses of a local class); it still counts in [reports]. */
    fun withdraw(d: GoktDiagnostic) {
        items.removeIf { it === d }
    }
}
