package gokotlin.intellij

/** Why a breakpoint cannot be set, in the words of the IDE (S8-11, ADR-0027). Pure: Delve's error text in, the reason out. */
object BreakpointValidation {
    const val INLINED = "inlined: this code has no Go statement of its own, set the breakpoint at the call site (docs/debugging.md, Inlined code)"

    private val NO_STATEMENT = Regex("""could not find statement at (.*):(\d+), please use a line with a statement""")

    /**
     * The reason for a breakpoint that Delve refused at line [line] (1-based). [nextLine] is the next line of the file that does take a breakpoint, when the plugin found one:
     * the breakpoint stays on its line (a moved breakpoint would surprise on the next edit) and the reason says where to go.
     */
    fun reason(delveError: String, line: Int, nextLine: Int?): String {
        val text = delveError.trim()
        val m = NO_STATEMENT.find(text)
        if (m != null) {
            val hint = nextLine?.let { " The next line with code is $it." } ?: ""
            return "No Go code is generated for line $line (a comment, a declaration, or code that the compiler removed or inlined).$hint"
        }
        if (text.contains("could not find function")) return "No Go function of that name: $text"
        return text.ifEmpty { "Delve refused the breakpoint" }
    }

    fun isNoStatement(delveError: String): Boolean = NO_STATEMENT.containsMatchIn(delveError)
}
