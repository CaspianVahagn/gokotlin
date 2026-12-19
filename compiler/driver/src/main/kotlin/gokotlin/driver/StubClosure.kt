package gokotlin.driver

import java.nio.file.Path

/**
 * P-198e (ADR-0045 B', cache key part "binding closure keys"): the binding stubs that a library compiled alone can see. A program's stub list holds the Go packages of the
 * program and of all its libraries (and the extension sources they use); a library's own analysis resolves only the `go.*` and `gokotlin.<extension>` names its files write,
 * and the names those stubs write in turn (`go.io.Reader` as a supertype in `go.bufio`). The closure over those names is the part of the stubs the library compile is given,
 * and its contents are the binding part of the library's cache key: the stubs are generated from the bind JSON of the packages' import closures (P-183) together with the
 * stub generator, `bind.nonNull` and the qualifier imports (P-303), so the content covers all of them, and the stubs of a Go package that only the program uses change no
 * library entry.
 *
 * Names come from the parse ([SourceFacts], the LightTree), never from the text. A name `go.a.b.c` may name a package `go.a.b`, a declaration of it, or the qualifier
 * `go.a` declares for `go.a.b` (P-295), so every package of its prefixes that has stubs is taken; an extension name `gokotlin.fs` takes the extension source of package
 * `gokotlin.fs`.
 */
object StubClosure {
    /** The files of [stubs] (in their order) that [sources] reach, directly or through other stubs; [facts] holds the facts of every source and stub. */
    fun of(sources: List<Path>, stubs: List<Path>, facts: (Path) -> SourceFacts): List<Path> {
        val byPackage = LinkedHashMap<String, MutableList<Path>>()
        for (s in stubs) byPackage.getOrPut(facts(s).packageName) { ArrayList() }.add(s)
        val taken = HashSet<Path>() // lookups only
        val seen = HashSet<String>() // lookups only
        val queue = ArrayDeque<String>()
        fun names(f: SourceFacts) {
            for (g in f.goNames) {
                var pkg = "go"
                if (seen.add(pkg)) queue += pkg
                for (part in g.path) {
                    pkg = "$pkg.$part"
                    if (seen.add(pkg)) queue += pkg
                }
            }
            for (e in f.extNames) if (seen.add("gokotlin.$e")) queue += "gokotlin.$e"
        }
        for (s in sources) names(facts(s))
        while (queue.isNotEmpty()) {
            for (file in byPackage[queue.removeFirst()].orEmpty()) if (taken.add(file)) names(facts(file))
        }
        return stubs.filter { it in taken }
    }
}
