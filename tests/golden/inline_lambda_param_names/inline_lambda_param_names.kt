// P-447 (NG-015): a parameter or local of a lambda may have any name that the inline function around it (group, withLock, use, forEachLine, ...) uses itself
import go.context.background
import go.context.Context
import go.sync.Mutex
import go.sync.RWMutex
import go.time.Millisecond
import gokotlin.concurrent.group
import gokotlin.concurrent.withLock
import gokotlin.concurrent.withRLock
import gokotlin.fs.withTempDir
import gokotlin.fs.forEachLine
import gokotlin.fs.writeText
import gokotlin.fs.writeAtomic
import gokotlin.fs.walk

class Res(val n: String) : Closeable { override fun close() { println("close $n") } }

inline fun <T> twice(block: (Int) -> T): T { val g = 1; val r = block(g + 1); println("twice $g"); return r }
inline fun build(block: StringBuilder.(Int, String) -> Unit): String { val sb = StringBuilder(); val n = 3; val s = "x"; sb.block(n, s); sb.append(n); return sb.toString() }

// P-505: a local of the lambda with the name of a parameter that the callee's own lambda has in Go
fun walked(d: String) { walk(d) { dir, entry -> val path = entry.isDir(); println(path); println(dir == d); null } }

fun main() {
    group(background()) { g -> go { println(g.err() == null) } }
    group(background()) { group -> go { println(group.err() == null) } }
    group(background()) { gctx -> go { println(gctx.err() == null) } }
    group(background()) { ctx ->
        group(ctx) { g -> go { println(g.err() == null) } }
        go { println(ctx.err() == null) }
    }
    val g = 7
    group(background()) { println(g); go { println(g + 1) } }
    println(g)
    val gctx = "outer"
    group(background()) { c -> println(gctx); println(c.err() == null) }
    val m = Mutex()
    m.withLock { val m = 3; println(m) }
    val rw = RWMutex()
    println(rw.withRLock { val rw = 4; rw + 1 })
    println(twice { g -> val r = g * 2; r + 1 })
    println(twice { r -> val g = r * 2; g + 1 })
    println(build { sb, n -> append(sb); append(n) })
    println(build { n, s -> val sb = n + 1; append(sb); append(s) })
    println(Res("a").use { primary -> val e = primary.n; val closeException = 1; e + closeException })
    withTempDir { d ->
        val path = d + "/f"
        writeText(path, "a\nb\n")
        forEachLine(path) { f -> val line = f; println(line) }
        forEachLine(path) { scanner -> println(scanner) }
        writeAtomic(path) { val tmp = "q"; writeString(tmp) }
        forEachLine(path) { file -> println(file) }
        walk(d) { dir, path -> println(dir == d); null }
        walked(d)
    }
}
