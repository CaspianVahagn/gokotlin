// P-455: a Go map that may be nil, given to a nullable variable or parameter through which it is written, is reported: the value could be made non-nil there
// only as a new map, which would swallow the entry
import go.encoding.pem.Block

fun add(m: MutableMap<String, String>?) {
    m?.put("a", "x")
}

fun main() {
    val b = Block()
    val n: MutableMap<String, String>? = b.headers
    n!!["a"] = "x"
    add(b.headers)
    val m = b.headers
    val q: MutableMap<String, String>? = m
    if (q != null) q["a"] = "x"
}
