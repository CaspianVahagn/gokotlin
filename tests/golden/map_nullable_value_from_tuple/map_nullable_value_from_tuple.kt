// `m[k]` of a map whose values are nullable (`Map<String, Double?>`): the map holds the boxes, so the lookup is the value itself (nil for a missing key,
// as for a null value), not a box of the box (P-196). The same from a tuple component, a destructured tuple, a variable, a property and a call.
class Holder(val m: Map<String, Double?>)
data class P(val x: Int, val y: Int)

fun scores(): Map<String, Double?> = mapOf("a" to 1.5, "b" to null)
fun scoresPair(): Pair<Map<String, Double?>, Int> = Pair(scores(), 2)

fun main() {
    val t = Pair(scores(), 1)
    println(t.first["a"])
    println(t.first["b"])
    println(t.first["z"])
    println(scoresPair().first["a"])
    val tr = Triple(1, "x", scores())
    println(tr.third["z"])
    val (m1, _) = t
    println(m1["a"])
    val m = scores()
    println("${m["a"]} ${m["z"]}")
    println(Holder(scores()).m["a"])
    println(scores()["b"])
    println(t.first["z"] ?: -1.0)
    println(t.first["a"]?.plus(1.0))
    println(t.first.containsKey("b"))
    // a mutable map of nullable values: a null is stored, a missing key is null too
    val counts: MutableMap<String, Int?> = mutableMapOf("x" to 1)
    counts["y"] = null
    counts["x"] = (counts["x"] ?: 0) + 1
    println("${counts["x"]} ${counts["y"]} ${counts.containsKey("y")} ${counts["q"]}")
    // a data class key (a key struct) and a key compared by equals (an rt.HashMap)
    val byPoint: Map<P, String?> = mapOf(P(1, 2) to "a", P(3, 4) to null)
    println("${byPoint[P(1, 2)]} ${byPoint[P(3, 4)]}")
    val hashed: Map<List<Int>, Int?> = mapOf(listOf(1) to 1, listOf(2) to null)
    println("${hashed[listOf(1)]} ${hashed[listOf(2)]} ${hashed[listOf(3)]}")
    // a nullable value given to a map of Any?: the value, not its box
    val any = mapOf<String, Any?>("n" to t.first["a"], "s" to "x")
    println(any["n"] is Double)
}
