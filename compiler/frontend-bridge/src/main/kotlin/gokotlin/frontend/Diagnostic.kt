package gokotlin.frontend

enum class Severity { ERROR, WARNING, INFO }

/** A frontend diagnostic with a 1-based line/column; independent of the Kotlin compiler's diagnostic types. */
data class Diagnostic(
    val severity: Severity,
    /** Path as given by the caller (stdlib files: `<stdlib>/kotlin/Any.kt`), null if the diagnostic has no file. */
    val file: String?,
    val line: Int,
    val col: Int,
    val message: String,
    /** Compiler diagnostic id such as `TYPE_MISMATCH`, for tests and tooling. */
    val id: String = "",
) {
    /** `file.kt:3:5: error: message` */
    fun render(): String {
        val where = if (file == null) "" else if (line > 0) "$file:$line:$col: " else "$file: "
        return where + severity.name.lowercase() + ": " + message
    }

    override fun toString(): String = render()
}
