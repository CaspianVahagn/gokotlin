// P-455: a write into a nil Go map field panics, also through the value of getOrPut / apply / also or a local: it never goes into a new map that nobody has.
// Where such a map is also read as a nullable value, that read is the empty map (not null), the write still panics.
import go.encoding.pem.Block

fun isNull(x: Any?): Boolean = x == null

class Holder(val view: Map<String, String>?) {
    var other: Map<String, String>? = null
}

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

fun look(m: MutableMap<String, String>, write: Boolean) {
    val q: Map<String, String>? = m
    println("look: ${q == null} ${q?.size}")
    if (write) m["a"] = "x"
}

fun view(m: MutableMap<String, String>, write: Boolean): Map<String, String>? {
    if (write) m["a"] = "x"
    return m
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
    attempt("parameter") { add(it.headers) }

    // reads before the write: the nil map is empty, not null
    attempt("alias") {
        val m = it.headers
        val q: Map<String, String>? = m
        println("${q == null} ${q?.size} ${isNull(m)} ${m["a"]} ${m.size}")
        m["a"] = "x"
    }
    attempt("function") { look(it.headers, true) }
    attempt("apply to nullable") {
        val q: Map<String, String>? = it.headers.apply { println(size) }
        println("${q == null} ${q?.size}")
        val r: Map<String, String>? = it.headers.also { m -> if (m.size > 0) m["b"] = "y" }
        println("${r == null} ${r?.size}")
    }
    attempt("branches") {
        val m = it.headers
        val q: Map<String, String>? = if (m.isEmpty()) m else null
        val w: Map<String, String>? = when (m.size) {
            0 -> m
            else -> null
        }
        println("${q == null} ${w == null}")
        m["a"] = "x"
    }
    attempt("property") {
        val m = it.headers
        val h = Holder(m)
        h.other = m
        println("${h.view == null} ${h.other == null} ${h.view?.size}")
        m["a"] = "x"
    }
    attempt("result") {
        val v = view(it.headers, false)
        println("${v == null} ${v?.size}")
        view(it.headers, true)
    }
    attempt("elvis, let") {
        val m = it.headers
        val q: Map<String, String>? = m
        val s = (q ?: mapOf("k" to "v")).size
        m.let { n -> println("$s ${isNull(n)}") }
        m["a"] = "x"
    }
    attempt("getOrPut to nullable") {
        val v: String? = it.headers.getOrPut("a") { "x" }
        println(v)
    }

    // reads of the nil map work, also where it becomes nullable
    val b = Block()
    val n: Map<String, String>? = b.headers
    println("${n == null} ${n?.size} ${isNull(b.headers)} ${b.headers["a"]}")
    val kotlinMap = mutableMapOf<String, String>()
    look(kotlinMap, true)
    println(view(kotlinMap, false)?.size)

    // a map that is there: the entry reaches Go
    b.headers = mutableMapOf("k" to "v")
    val r = b.headers.getOrPut("a") { "x" }
    val s = b.headers.getOrPut("a") { "y" }
    val m = b.headers.apply { put("b", "z") }
    val alias: Map<String, String>? = m
    look(b.headers, true)
    println("$r $s ${b.headers.size} ${m.size} ${alias?.size}")
}
