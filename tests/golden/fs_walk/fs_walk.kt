import go.io.fs.skipAll
import go.io.fs.skipDir
import go.os.dirFS
import gokotlin.fs.*

// P-288: gokotlin.fs walk and walkFiles over a path and an fs.FS. The case builds a temporary tree and prints paths relative to it, never the temporary directory.
fun build(root: String) {
    mkdirAll("$root/a/b")
    mkdirAll("$root/c")
    writeText("$root/a/x.txt", "x")
    writeText("$root/a/b/y.kt", "yy")
    writeText("$root/c/z.kt", "zzz")
    writeText("$root/top.kt", "top")
}

// lexical order per directory; skipDir on a directory skips its subtree
fun listed(root: String): List<String> {
    val out = mutableListOf<String>()
    walk(root) { path, entry ->
        val rel = path.removePrefix(root).removePrefix("/")
        if (entry.isDir() && rel == "a/b") return@walk skipDir
        out.add((if (entry.isDir()) "d " else "f ") + rel)
        null
    }
    return out
}

// skipAll ends the walk
fun firstTwo(root: String): List<String> {
    val out = mutableListOf<String>()
    walk(root) { path, entry ->
        if (!entry.isDir()) out.add(path.removePrefix("$root/"))
        if (out.size == 2) skipAll else null
    }
    return out
}

fun kotlinFiles(root: String): List<String> = walkFiles(root).filter { it.endsWith(".kt") }.map { it.removePrefix("$root/") }

fun inFS(fsys: go.io.fs.FS): List<String> {
    val out = mutableListOf<String>()
    fsys.walk { path, entry ->
        out.add((if (entry.isDir()) "d " else "f ") + path)
        if (entry.isDir() && path == "c") skipDir else null
    }
    return out
}

// another error ends the walk and is thrown
fun stopsAt(root: String): String {
    try {
        walk(root) { path, _ -> if (path.endsWith("y.kt")) go.io.fs.errPermission else null }
        return "walked"
    } catch (e: GoError) {
        return "GoError: " + e.message
    }
}

// a missing root: the error reaches the caller, the visitor is not called
fun missing(root: String): String {
    var called = 0
    try {
        walk("$root/nope") { _, _ ->
            called++
            null
        }
        return "walked"
    } catch (e: GoError) {
        return "GoError: called=$called " + e.message!!.contains("no such file")
    }
}

fun missingFiles(root: String): Boolean =
    try {
        walkFiles("$root/nope")
        false
    } catch (e: GoError) {
        true
    }

fun main() {
    withTempDir { root ->
        build(root)
        println(listed(root))
        println(firstTwo(root))
        println(kotlinFiles(root))
        println(inFS(dirFS(root)!!))
        println(dirFS(root)!!.walkFiles("a"))
        println(dirFS(root)!!.walkFiles())
        println(stopsAt(root).replace(root, "<root>"))
        println(missing(root))
        println(missingFiles(root))
    }
}
