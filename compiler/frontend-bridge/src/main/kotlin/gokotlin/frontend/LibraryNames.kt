package gokotlin.frontend

/**
 * P-148 (GK-004): the `gokotlin.*` package that declares a public top-level name, for the hint `(import gokotlin.X)` on an unresolved reference. The table is derived from the
 * shipped sources ([StdlibSources] of `stdlib/src`, [ExtSources] of `stdlib/ext`), so it cannot drift from the library. A declaration without a visibility modifier is public
 * (Kotlin's default); `private`, `internal` and `protected` ones are left out, and so is the `gokotlin.internal` package.
 */
object LibraryNames {
    private val PACKAGE = Regex("""(?m)^package\s+([\w.]+)""")

    // a column-0 declaration: its modifiers, the keyword, type parameters, a receiver type, then the name (`fun <T> Array<T>.first()` is `first`)
    private val DECLARATION = Regex(
        """(?m)^(?:(?:public|inline|operator|infix|suspend|external|tailrec|const|data|annotation|enum|sealed|abstract|open|value|expect|actual)\s+)*""" +
            """(?:fun|class|val|var|object|interface|typealias)\s+(?:<[^>]*>\s*)?(?:[\w.<>?*, ]+\.)?(\w+)""",
    )

    /** The names declared by the library packages `gokotlin`, `gokotlin.<name>` (`concurrent`, `http`, `sync`), mapped to the packages declaring them, sorted. */
    private val packagesByName: Map<String, List<String>> by lazy {
        val sources = StdlibSources.files().map { it.text } + ExtSources.sources().map { it.text }
        sources.flatMap { declarations(it) }
            .filter { (pkg, _) -> pkg == "gokotlin" || (pkg.startsWith("gokotlin.") && !pkg.startsWith("gokotlin.internal")) }
            .groupBy({ it.second }, { it.first })
            .mapValues { (_, pkgs) -> pkgs.distinct().sorted() }
            .toSortedMap()
    }

    /** The `(package, name)` pairs of the public top-level declarations of one source [text]. */
    internal fun declarations(text: String): List<Pair<String, String>> {
        val pkg = PACKAGE.find(text)?.groupValues?.get(1) ?: return emptyList()
        return DECLARATION.findAll(text).map { pkg to it.groupValues[1] }.toList()
    }

    /** The library packages that declare [name] as a public top-level declaration (empty when none does). */
    fun packagesOf(name: String): List<String> = packagesByName[name].orEmpty()

    /** The public top-level names that the library package [pkg] declares, sorted (P-180: each can be imported by name). */
    fun namesOf(pkg: String): List<String> = packagesByName.filterValues { pkg in it }.keys.toList()

    /**
     * P-162 (GK-021): names that a `gokotlin.*` library declared up to 0.4.0-alpha and that are now only in a Go binding, mapped to that binding's package: `background()` and
     * `todo()` of `gokotlin.concurrent` are the stub's `go.context.background()` / `todo()` (non-null since P-160). A program written against the old library gets the import
     * in the unresolved-reference hint. Empty for any other name, and for a name that a library declares again ([packagesOf] wins).
     */
    fun goPackagesOf(name: String): List<String> = if (packagesOf(name).isEmpty()) MOVED_TO_GO[name].orEmpty() else emptyList()

    private val MOVED_TO_GO = mapOf("background" to listOf("go.context"), "todo" to listOf("go.context"))

    /** The packages that every Kotlin file imports without an import directive (Kotlin's default imports; `kotlin.jvm` has no gokotlin sources). */
    val DEFAULT_IMPORTS: List<String> =
        listOf("kotlin", "kotlin.annotation", "kotlin.collections", "kotlin.comparisons", "kotlin.io", "kotlin.ranges", "kotlin.sequences", "kotlin.text")

    /** The public top-level names of the stdlib sources in a [DEFAULT_IMPORTS] package, mapped to the first such package declaring them (in the order of [DEFAULT_IMPORTS]). */
    private val defaultImportedByName: Map<String, String> by lazy {
        StdlibSources.files().flatMap { declarations(it.text) }
            .filter { (pkg, _) -> pkg in DEFAULT_IMPORTS }
            .groupBy({ it.second }, { it.first })
            .mapValues { (_, pkgs) -> pkgs.minBy { DEFAULT_IMPORTS.indexOf(it) } }
            .toSortedMap()
    }

    /**
     * P-180 (GK-044): the default-imported package (`kotlin`, `kotlin.collections`, ...) whose stdlib source declares [name] as a public top-level declaration, or null. `Chan`, `go`,
     * `defer` and `select` are declared in package `kotlin`, like the other interop intrinsics, so they need no import: an import of them from another package is unresolved.
     */
    fun defaultImportPackageOf(name: String): String? = defaultImportedByName[name]
}
