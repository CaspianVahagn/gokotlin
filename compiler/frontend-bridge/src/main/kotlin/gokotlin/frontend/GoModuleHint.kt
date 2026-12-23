package gokotlin.frontend

import java.nio.file.Files
import java.nio.file.Path

/**
 * P-451 (NG-011): the Kotlin package of a module of `go.mod` that an unresolved `go.` import spells differently (`go.github.com.nats_io.nats_go.connect` for
 * `github.com/nats-io/nats.go`): the two names are the same words, and a `.`, `_` or `-` of one stands where the other has another of them.
 */
internal object GoModuleHint {
    /** The module paths that [root]`/go.mod` requires, in its order; none when there is no readable go.mod. */
    fun modules(root: Path?): List<String> {
        val lines = root?.resolve("go.mod")?.let { f -> runCatching { Files.readAllLines(f) }.getOrNull() } ?: return emptyList()
        val out = ArrayList<String>()
        var block = false
        for (raw in lines) {
            val words = raw.substringBefore("//").split(' ', '\t').filter { it.isNotEmpty() }
            when {
                words.isEmpty() -> {}
                block -> if (words[0] == ")") block = false else out += words[0].removeSurrounding("\"")
                words[0] == "require" && words.getOrNull(1) == "(" -> block = true
                words[0] == "require" && words.size > 2 -> out += words[1].removeSurrounding("\"")
            }
        }
        return out
    }

    /** The names of the Kotlin package of the Go import path [module], as the stubs write it: `go`, then each element between `/` and `.`. */
    private fun kotlinNames(module: String): List<String> = listOf("go") + module.split('/', '.').map { part ->
        val s = String(CharArray(part.length) { i -> if (part[i].isLetterOrDigit() || part[i] == '_') part[i] else '_' })
        if (s.isEmpty() || s[0].isDigit()) "_$s" else s
    }

    private fun words(names: List<String>): List<String> = names.flatMap { n -> n.split('.', '_', '-').filter { it.isNotEmpty() } }

    /** The hint for the unresolved import whose names are [names] (`go`, ...), or null when no module of [modules] is meant, or its package is spelled right. */
    fun of(names: List<String>, modules: List<String>): String? {
        val given = words(names)
        var best: String? = null
        var size = 0
        for (module in modules) {
            val pkg = kotlinNames(module)
            if (names.size >= pkg.size && names.subList(0, pkg.size) == pkg) return null
            val w = words(pkg)
            if (w.size > size && given.size >= w.size && given.subList(0, w.size) == w) {
                best = "the Go module $module is the Kotlin package ${pkg.joinToString(".")}"
                size = w.size
            }
        }
        return best
    }
}
