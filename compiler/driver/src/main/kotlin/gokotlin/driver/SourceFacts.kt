package gokotlin.driver

import gokotlin.frontend.SourceNames

/**
 * P-205: what the project layout of the CLI (`ProjectLayout`, `Dependencies.boundaryProblems`) reads from one Kotlin source before anything is compiled: its Kotlin
 * package, whether it declares the program's `fun main`, and its `go.<path>` names with their positions. A view in plain types of the parsed file ([SourceNames], the
 * LightTree of `frontend-bridge`), which the CLI does not see; before P-205 the CLI found these with regexes over the text.
 *
 * P-206 (Q552): plain values, so that [SourceFactsCache] can keep them in `build/gokt` and a build with nothing to do reads them back without parsing (the parser needs the
 * IntelliJ application). Only [of] parses.
 */
class SourceFacts(
    /** The name of the package directive, backticks removed; `""` for the default package. */
    val packageName: String,
    /** True when the file declares a top-level `fun main(...)` (no receiver, no type parameters; any modifiers and parameters). */
    val declaresMain: Boolean,
    /** The `go.<path>` names of the file in source order: its import directives (at the directive) and its qualified names in code and types (at the `go`). */
    val goNames: List<GoName>,
    /**
     * P-198e: the `<name>` of every `gokotlin.<name>...` import or qualified name, sorted and distinct: the compiler-shipped extension sources (`gokotlin.fs`, ADR-0038) a file can
     * use, which decide the binding stubs a library compiled alone needs ([StubClosure]). Names of the stdlib (`gokotlin.GoName`) are listed too and match no extension.
     */
    val extNames: List<String> = emptyList(),
) {
    /** A `go.<path>` name: [path] the names after `go` (backticks removed); [isImport] for an import directive, else a qualified name. */
    class GoName(val path: List<String>, val line: Int, val column: Int, val isImport: Boolean) {
        override fun equals(other: Any?): Boolean = other is GoName && path == other.path && line == other.line && column == other.column && isImport == other.isImport
        override fun hashCode(): Int = ((path.hashCode() * 31 + line) * 31 + column) * 31 + isImport.hashCode()
        override fun toString(): String = "${if (isImport) "import " else ""}go.${path.joinToString(".")}@$line:$column"
    }

    override fun equals(other: Any?): Boolean = other is SourceFacts && packageName == other.packageName && declaresMain == other.declaresMain && goNames == other.goNames && extNames == other.extNames
    override fun hashCode(): Int = ((packageName.hashCode() * 31 + declaresMain.hashCode()) * 31 + goNames.hashCode()) * 31 + extNames.hashCode()
    override fun toString(): String = "SourceFacts(package=$packageName, main=$declaresMain, go=$goNames, ext=$extNames)"

    companion object {
        /** The facts of [text], the content of one `.kt` file: parses it ([SourceNames]; the first call in a process creates the IntelliJ application). */
        fun of(text: String): SourceFacts {
            val names = SourceNames.of(text)
            val goNames = (names.imports.map { it to true } + names.qualified.map { it to false })
                .filter { (n, _) -> n.names[0] == "go" }
                .sortedWith(compareBy({ it.first.line }, { it.first.column }))
                .map { (n, import) -> GoName(n.names.drop(1), n.line, n.column, import) }
            val extNames = (names.imports + names.qualified).filter { it.names[0] == "gokotlin" }.map { it.names[1] }.distinct().sorted()
            return SourceFacts(names.packageName, names.declaresMain, goNames, extNames)
        }
    }
}
