// P-882: a mutable map of a wider value type takes pairs of a narrower one, in every form of `+=` and `+`.
interface Shape { val n: Int }
data class Sq(override val n: Int) : Shape
fun <K : Comparable<K>, V> show(m: Map<K, V>) = println(m.toList().sortedBy { it.first })
fun pairsOf(): List<Pair<String, Int>> = listOf("g" to 7, "g" to 8)
fun <T> add(m: MutableMap<String, T>, xs: List<Pair<String, T>>) { m += xs }
fun main() {
    val list = listOf("a" to 1, "a2" to 2)
    val arr = arrayOf("b" to 2)
    val seq = sequenceOf("c" to 3)
    val pair = "d" to 4
    val map = mapOf("e" to 5)
    val set = setOf("f" to 6)
    val ml = mutableListOf("h" to 9)
    val m = mutableMapOf<String, Int?>("z" to null)
    m += list; m += arr; m += seq; m += pair; m += map; m += set; m += pairsOf(); m += ml; m += emptyList(); m += ("n" to null)
    m.plusAssign(listOf("q" to 1))
    show(m); println(m["a"] == 1); println(m["n"] == null && "n" in m)
    val a = mutableMapOf<String, Any>()
    a += list; a += arr; a += seq; a += pair; a += map; a += set; a += pairsOf(); a += "s" to Sq(1); a += listOf("t" to "u")
    show(a)
    val s = mutableMapOf<String, Shape>()
    val sq = listOf("a" to Sq(1)); val sqa = arrayOf("b" to Sq(2)); val sqs = sequenceOf("c" to Sq(3)); val sp = "d" to Sq(4); val sm = mapOf("e" to Sq(5))
    s += sq; s += sqa; s += sqs; s += sp; s += sm
    show(s)
    val w = mutableMapOf<String, Any?>()
    w += "a" to 1; w += listOf<Pair<String, Int>>()
    println(w.size); println(w["a"])
    val r: Map<String, Int?> = mapOf("x" to null)
    show(r + list); show(r + arr); show(r + seq); show(r + pair); show(r + map); show(r + set); show(r + pairsOf()); show(r + ml); show(r + emptyList()); show(r + listOf<Pair<String, Int?>>("v" to null))
    val sh: Map<String, Shape> = mapOf("x" to Sq(0))
    show(sh + sq); show(sh + sqa); show(sh + sqs); show(sh + sp); show(sh + sm)
    val an: Map<String, Any> = mapOf("x" to 1.5)
    show(an + list); show(an + arr); show(an + seq); show(an + pair); show(an + map)
    val same = mapOf("x" to 1)
    show(same + list); show(same + arr); show(same + seq); show(same + pair); show(same + map); show(same + emptyList())
    var v: Map<String, Int?> = r
    v += list; v += pair; v += arr; v += seq; v += map
    show(v)
    val wide: Map<String, Any?> = r + list
    show(wide)
    val lm = linkedMapOf<String, Int?>("k" to null)
    lm += list; lm += arr; lm += seq; lm += pair; lm += map
    println(lm)
    val g = mutableMapOf<String, Int?>(); add(g, listOf("a" to 1)); show(g)
    m.putAll(map); m.putAll(list); show(m)
    val folded = list.fold(r) { acc, p -> acc + p }
    show(folded)
    val nest = mutableMapOf<String, List<Shape>>(); nest += listOf("a" to listOf(Sq(1))); val nl = listOf("b" to listOf(Sq(2))); nest += nl; show(nest)
}
