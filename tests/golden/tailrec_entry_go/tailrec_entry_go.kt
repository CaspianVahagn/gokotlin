import go.encoding.json.unmarshal

// P-818: a value of a Go map or one that Go writes through a pointer may be a nil slice, so the test for nil stays in the loop; it is once before it for the map, which no round changes
fun text(xs: List<Int>?): String = if (xs == null) "null" else "$xs"

tailrec fun values(xs: List<Int>, m: Map<String, List<Int>>, n: Int): String { if (n == 0) return text(xs); for ((_, v) in m) return values(v, m, n - 1); return "none" }
// the variable `xs` of the loop hides the parameter
tailrec fun hidden(xs: List<Int>, m: Map<String, List<Int>>, n: Int): String { if (n == 0) return text(xs); for ((_, xs) in m) return hidden(xs, m, n - 1); return "none" }
tailrec fun written(xs: List<Int>, n: Int): String { if (n == 1) unmarshal("null".toByteArray(), ptr(xs)); return if (n == 0) text(xs) else written(xs, n - 1) }

fun main() {
    val m: Map<String, List<Int>> = HashMap()
    unmarshal("""{"a": null}""".toByteArray(), ptr(m))
    val fs: List<(List<Int>, Map<String, List<Int>>, Int) -> String> = listOf(::values, ::hidden)
    println(fs.map { f -> f(listOf(1), m, 1) + f(listOf(1), m, 2) + f(listOf(1), emptyMap(), 1) + f(listOf(1), m, 0) })
    val w: (List<Int>, Int) -> String = ::written
    println(w(listOf(1), 0) + w(listOf(1), 2))
}
