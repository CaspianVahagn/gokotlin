package gokotlin.goast

/**
 * Per-file import bookkeeping (spec 02#imports). Codegen asks for a package by import path and gets the
 * qualifier to use in the generated code; on a name clash the later package gets `name2`, `name3`, ...
 *
 * Only insertion-ordered structures are used; [toImports] is sorted (std-lib group first, then others), so the
 * result is deterministic for a given sequence of [use] calls.
 */
class ImportRegistry(reserved: Collection<String> = emptyList()) {
    private val byPath = LinkedHashMap<String, Entry>()
    private val taken = LinkedHashSet<String>(reserved)

    private class Entry(val name: String, val realName: String)

    /**
     * Registers [path] and returns its local qualifier. Repeated calls return the same name.
     * [packageName] is the real package clause name when it differs from the path's last element
     * (e.g. `gopkg.in/yaml.v3` -> `yaml`).
     */
    fun use(path: String, packageName: String? = null): String {
        byPath[path]?.let { return it.name }
        val real = packageName ?: defaultName(path)
        var name = real
        var n = 2
        while (name in taken) name = "$real${n++}"
        taken += name
        byPath[path] = Entry(name, real)
        return name
    }

    /**
     * Sorted imports; an alias is set only when the chosen qualifier differs from the real package name. With [used] (the qualifiers that the file mentions,
     * see [Qualifiers]) a package nobody mentions is left out: a type that was mapped but not written leaves no import behind.
     */
    fun toImports(used: Set<String>? = null): List<GoImport> =
        byPath.entries
            .filter { (_, e) -> used == null || e.name in used }
            .map { (path, e) -> GoImport(path, if (e.name != e.realName) e.name else null) }
            .sortedWith(compareBy<GoImport>({ if (Imports.isStd(it.path)) 0 else 1 }, { it.path }))

    companion object {
        private val MAJOR_VERSION = Regex("v[0-9]+")

        /** Package name guessed from an import path: last element, skipping a `/vN` major-version suffix. */
        fun defaultName(path: String): String {
            val parts = path.split('/')
            var last = parts.last()
            if (parts.size > 1 && MAJOR_VERSION.matches(last)) last = parts[parts.size - 2]
            val cleaned = last.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
            val ident = if (cleaned.isEmpty() || cleaned[0].isDigit()) "_$cleaned" else cleaned
            return if (ident in GoNames.KEYWORDS) "${ident}_" else ident
        }
    }
}

object Imports {
    /** Std-lib import paths have no dot in their first element. */
    fun isStd(path: String): Boolean = '.' !in path.substringBefore('/')
}
