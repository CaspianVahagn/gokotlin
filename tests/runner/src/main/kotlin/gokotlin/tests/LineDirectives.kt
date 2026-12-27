package gokotlin.tests

import java.nio.file.Files
import java.nio.file.Path

/** P-732: every `//line file:line:col` of a generated file names a place inside its source (Definition of Done 4). */
internal object LineDirectives {
    private val DIRECTIVE = Regex("""^\s*//line (.+):(\d+):(\d+)$""")

    /**
     * The first directive of [go] that points past the end of its file or of its line, as a message, or null. A source is found by its file name among [sources];
     * a directive that names no file of them (the placeholder path of a library) is not checked. A column may be the one behind the last character of its line.
     */
    fun problem(go: List<Path>, sources: List<Path>): String? {
        val byName = sources.associateBy { it.fileName.toString() }
        val texts = HashMap<String, List<String>?>()
        for (f in go) for ((n, directive) in Files.readAllLines(f).withIndex()) {
            val (path, line, col) = DIRECTIVE.matchEntire(directive)?.destructured ?: continue
            val name = path.substringAfterLast('/')
            val text = texts.getOrPut(name) { byName[name]?.let { Files.readAllLines(it) } } ?: continue
            val end = text.getOrNull(line.toInt() - 1)?.length
            if (end == null || col.toInt() > end + 1) return "${f.fileName}:${n + 1}: `${directive.trim()}` points past the end of " +
                if (end == null) "$name (${text.size} lines)" else "line $line of $name ($end characters)"
        }
        return null
    }
}
