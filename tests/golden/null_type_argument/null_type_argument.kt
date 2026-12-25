// P-496: `Nothing?` as a type argument is Go's any: `listOf(null, null)`, `1 to null`, `mapOf("a" to null)`
class Box<T>(val v: T)
fun <T> id(x: T): T = x
fun <T> two(a: T, b: T): List<T> = listOf(a, b)
fun show(xs: List<String?>): String = xs.joinToString { it ?: "-" }
fun showP(p: Pair<Int, String?>): String = "${p.first}:${p.second ?: "-"}"
fun showI(p: Pair<String, Int?>): Int = p.second ?: -1
fun main() {
    println(listOf(null, null))
    println(listOf(null, null).size)
    val ns = listOf(null, null)
    println(show(ns))
    println(listOf("a" to null))
    println(Pair(1, null))
    println(Triple(1, "a", null))
    println(mapOf("a" to null))
    println(mapOf("a" to null).containsKey("a"))
    val p = 1 to null
    println(showP(p))
    println(p.second == null)
    println(p.second)
    println(showI("k" to null))
    val m = mapOf("a" to null)
    for ((k, v) in m) println("$k $v")
    for (n in ns) println(n)
    println(ns.map { it == null })
    println(ns.first() ?: "none")
    println(Box(null).v)
    println(id(null))
    println(two(null, null))
    val x = null
    println(x)
    println(x ?: 5)
    val any: Any? = p
    println(any)
    val l: List<Any?> = ns
    println(l)
    println(ns == listOf<String?>(null, null))
    println(p == Pair<Int, String?>(1, null))
    println(runCatching { null }.getOrNull())
    println(runCatching { null }.isSuccess)
    val f = { null }
    println(f())
    val q: List<Pair<String, Int?>> = listOf("a" to null)
    println(q)
    val ml = mutableListOf(null, null); ml.add(null); println(ml.size)
    println(listOf(listOf(null)))
    println("${null}")
    println(listOf(null) + listOf("a"))
    println(arrayOf(1 to null).size)
    val o: Pair<Int, Nothing?> = 3 to null
    println(o)
    fun nn(): Nothing? = null
    println(nn())
    println(nn() ?: "e")
}
