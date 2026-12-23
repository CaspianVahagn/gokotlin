// P-455: a write into a nil Go map field panics, also through the value of getOrPut / apply / also or a local: it never goes into a new map that nobody has
import go.encoding.pem.Block

class Opt(var name: String)

fun isNull(x: Any?): Boolean = x == null

fun attempt(label: String, write: (Block) -> Unit) {
    val b = Block()
    try {
        write(b)
        println("$label: size=${b.headers.size}")
    } catch (e: GoError) {
        println("$label: ${e.message}")
    }
}

fun add(m: MutableMap<String, String>) {
    m["a"] = "x"
}

fun main() {
    attempt("set") { it.headers["a"] = "x" }
    attempt("getOrPut value") {
        val r = it.headers.getOrPut("a") { "x" }
        println(r)
    }
    attempt("getOrPut statement") { it.headers.getOrPut("a") { "x" } }
    attempt("putIfAbsent") { println(it.headers.putIfAbsent("a", "x")) }
    attempt("also") { b -> println(b.headers.also { it["a"] = "x" }.size) }
    attempt("apply") { b -> println(b.headers.apply { put("a", "x") }.size) }
    attempt("local") {
        val m = it.headers
        m["a"] = "x"
        println(isNull(m))
    }
    attempt("parameter") {
        val m = it.headers
        add(m)
        println(isNull(m))
    }

    // reads of the nil map work, also where it becomes nullable
    val b = Block()
    val n: Map<String, String>? = b.headers
    println("${n == null} ${n?.size} ${isNull(b.headers)} ${b.headers["a"]}")

    // a map that is there: the entry reaches Go
    b.headers = mutableMapOf("k" to "v")
    val r = b.headers.getOrPut("a") { "x" }
    val s = b.headers.getOrPut("a") { "y" }
    val m = b.headers.apply { put("b", "z") }
    println("$r $s ${b.headers.size} ${m.size}")
}
