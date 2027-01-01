@file:OptIn(ExperimentalStdlibApi::class)
// P-872: allDistinct and allDistinctBy of Kotlin 2.4: as often as on the JVM a selector and a hashCode run, and nothing after the first repeated value
data class K(val a: Int, val b: String)
class Loud(val n: Int) { override fun hashCode(): Int { println("hash $n"); return n }; override fun equals(other: Any?) = other is Loud && other.n == n }
enum class C { R, G }
fun <T> dis(xs: List<T>) = xs.allDistinct()
fun p(s: String, b: Boolean) = println("$s $b")
fun main() {
    p("empty", emptyList<Int>().allDistinct()); p("one", listOf(1).allDistinct()); p("two", listOf(1, 1).allDistinct()); p("three", listOf(1, 2, 3).allDistinct())
    p("str", mutableListOf("a", "b", "a").allDistinct()); p("data", listOf(K(1, "a"), K(1, "a")).allDistinct()); p("data2", listOf(K(1, "a"), K(2, "a")).allDistinct())
    p("loud1", listOf(Loud(1)).allDistinct()); p("loud", listOf(Loud(1), Loud(2), Loud(1), Loud(3)).allDistinct())
    p("nan", listOf(Double.NaN, Double.NaN).allDistinct()); p("zero", listOf(0.0, -0.0).allDistinct()); p("nanf", floatArrayOf(Float.NaN, Float.NaN).allDistinct())
    p("lists", listOf(listOf(1), listOf(1)).allDistinct()); p("enum", listOf(C.R, C.G).allDistinct()); p("gen", dis(listOf(1, 1))); p("genS", dis(listOf("x", "y")))
    p("arr", arrayOf(1, 2, 1).allDistinct()); p("ints", intArrayOf(1, 2).allDistinct()); p("bools", booleanArrayOf(true, false, true).allDistinct()); p("arr0", arrayOf<String>().allDistinct()); p("darr", doubleArrayOf(0.0, -0.0).allDistinct())
    p("set", setOf(1, 2).allDistinct()); p("keys", mapOf(1 to 2, 2 to 2).keys.allDistinct()); p("vals", mapOf(1 to 2, 2 to 2).values.allDistinct())
    val it: Iterable<Int> = listOf(1, 2, 2); p("iter", it.allDistinct())
    val s = sequenceOf(1, 2, 1, 4).filter { println("gen $it"); true }
    p("seq", s.allDistinct()); p("seqBy", s.allDistinctBy { println("sel $it"); it }); p("seq1", sequenceOf(1).allDistinctBy { println("never"); it })
    p("by", listOf("a", "bb", "cc", "d").allDistinctBy { println("sel $it"); it.length }); p("by1", listOf("a").allDistinctBy { println("never"); it })
    p("byArr", arrayOf("a", "bb", "cc", "d").allDistinctBy { println("sel $it"); it.length }); p("byNull", listOf("a", "b").allDistinctBy { K(it.length, "") })
    p("nothing", listOf(1).mapNotNull { null }.allDistinct())
    p("range", (1..3).allDistinctBy { it % 2 })
    if (!listOf(1, 1).allDistinct()) println("dup")
    listOf(1, 1).allDistinct()
    fun f(xs: List<String>): Boolean { if (!xs.allDistinctBy { if (it == "") return true; it }) return false; return xs.size > 1 }
    p("ret", f(listOf("a", "", "a")))
}
