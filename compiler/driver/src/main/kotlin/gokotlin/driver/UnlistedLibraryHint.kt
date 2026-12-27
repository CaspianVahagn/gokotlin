package gokotlin.driver

import gokotlin.frontend.SourceNames
import java.nio.file.Files
import java.util.TreeMap
import java.util.TreeSet

/**
 * P-397 (Q932, ADR-0045 "Amended in P-198e", Library-to-library): a library sees only the libraries its own `gokt.yaml` lists. When the compile of a library fails with an
 * unresolved name that a library of the same build declares and this one does not list, the failure gets one more line that names the fix.
 *
 * How the declaration is found: not by text search. The unresolved name is the quoted name of Kotlin's `Unresolved reference 'name'` (compiler output, not source). It is
 * matched against the Kotlin sources of the other libraries of the build, read as syntax trees ([SourceNames]: the package directive and the names of the top-level
 * declarations that are not `private` or `internal`): the name is a top-level declaration of a package of that library, or the first name of such a package (Kotlin reports
 * `import base.shout` as `Unresolved reference 'base'` when no package `base` is visible). A name that no other library provides gets no hint. One line per missing library,
 * in the order of the names of the libraries.
 */
internal object UnlistedLibraryHint {
    private val UNRESOLVED = Regex("""error: Unresolved reference '([^']+)'""")

    fun add(failed: CompileResult, lib: LibraryInput, libraries: List<LibraryInput>): CompileResult {
        if (failed.diagnostics.none { it.contains("Unresolved reference '") }) return failed
        val names = TreeSet<String>()
        for (d in failed.diagnostics) UNRESOLVED.find(d)?.let { names += it.groupValues[1] }
        if (names.isEmpty()) return failed
        val hints = TreeMap<String, String>() // library name -> line
        for (other in libraries.sortedBy { it.name }) {
            if (other.name == lib.name || other.name in lib.dependsOn) continue
            val provided = names.mapNotNull { n -> provides(other, n) }.sortedBy { !it.declaration } // a declaration names the use better than its package
            if (provided.isEmpty()) continue
            val yaml = if (lib.name.startsWith("path: ")) lib.name.removePrefix("path: ").trimEnd('/') + "/gokt.yaml" else "its gokt.yaml"
            hints[other.name] = "${lib.name} uses ${other.name} (${provided.first().text}) but does not list it: add \"${entry(other)}\" to the dependencies of $yaml" + standIn(other)
        }
        if (hints.isEmpty()) return failed
        return CompileResult(failed.exitCode, failed.diagnostics + hints.values, failed.files, failed.internalError, demands = failed.demands)
    }

    /**
     * P-747: what a library writes to list [other]. A library can list `module:` entries only (a `path:` is honoured in the project that is built alone, ADR-0045 #3), so a
     * library that the project has as a `path:` is named by the module of its `go.mod`; the project's `path:` entry stands in for it, whatever the version says.
     */
    private fun entry(other: LibraryInput): String {
        if (!other.name.startsWith("path: ")) return other.name
        val module = runCatching { Files.readAllLines(other.root.resolve("go.mod")) }.getOrDefault(emptyList())
            .map { it.substringBefore("//").trim() }.firstOrNull { it.startsWith("module ") }?.removePrefix("module ")?.trim()?.trim('"')
        return "module: ${module ?: "<its module path>"}@v0.0.0"
    }

    private fun standIn(other: LibraryInput): String =
        if (other.name.startsWith("path: ")) " (a library lists module: entries only; the project keeps \"${other.name}\", which stands in for that module at any version)" else ""

    /** What [other] provides under [name]: `package.name` of a public top-level declaration, `package <first name>` of a package that starts with it; null when neither. */
    private class Provided(val text: String, val declaration: Boolean)

    private fun provides(other: LibraryInput, name: String): Provided? {
        var package0: Provided? = null
        for (src in other.sources) {
            if (src in other.fixtureSources) continue
            val n = try { SourceNames.of(Files.readString(src)) } catch (e: Exception) { continue }
            if (name in n.declared) return Provided((if (n.packageName.isEmpty()) "" else n.packageName + ".") + name, true)
            if (package0 == null && n.packageName.substringBefore('.') == name) package0 = Provided("package ${n.packageName}", false)
        }
        return package0
    }
}
