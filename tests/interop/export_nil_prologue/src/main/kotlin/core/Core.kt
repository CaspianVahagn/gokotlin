package core

// P-412 (Q903): a library (no top-level `fun main`) is called by Go directly, which may pass nil for a non-null array, list, map or set parameter. As P-346 does for
// lambdas and Go interface methods, an exported function or member makes the parameter non-nil on entry when the body lets it reach a nullable place; the Go consumer is
// nil_test.go next to src/.

fun f(b: ByteArray): Boolean {
    var last: ByteArray? = b
    return last == null
}

fun g(xs: List<Int>): String {
    val m: List<Int>? = xs
    return if (m == null) "null" else "size ${m.size}"
}

// never reaches a nullable place: no prologue
fun total(xs: List<Int>): Int {
    var sum = 0
    for (x in xs) sum += x
    return sum
}

fun count(m: Map<String, Int>): Int = m.size

class Store {
    private var kept: Set<String>? = null

    fun keep(s: Set<String>) {
        kept = s
    }

    fun has(): Boolean = kept != null

    // a private function is never called by Go
    private fun hidden(b: ByteArray): Boolean {
        val x: ByteArray? = b
        return x == null
    }

    fun viaHidden(b: ByteArray): Boolean = hidden(b)
}

internal fun internalOnly(xs: List<Int>): Boolean {
    val m: List<Int>? = xs
    return m == null
}
