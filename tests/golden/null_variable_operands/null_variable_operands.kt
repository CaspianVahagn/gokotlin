// P-870: a `val b = null` (and the null of a function that gives nothing else) is the null of the element type where it is the operand of `+`, `-`, `in` or the argument of a list, set or map function.
fun nothing() = null
fun main() {
    val b = null
    val xs = listOf<String?>("a", null)
    println(xs + b); println(xs - b); println(xs.plus(b)); println(xs.minus(b)); println(xs.plusElement(b)); println(xs.minusElement(b))
    println(listOf<Int?>(1, null) + b); println(listOf<Int?>(1, null) - b)
    println(xs + nothing()); println(xs - nothing())
    val m = mutableListOf<String?>("a", null)
    m += b; println(m); m -= b; println(m); m.add(b); println(m); m.remove(b); println(m); m.add(0, b); println(m); m[0] = b; println(m)
    println(b in m); println(m.indexOf(b)); println(m.contains(b)); println(m.lastIndexOf(b))
    val i = mutableListOf<Int?>(1); i += b; println(i); i.add(b); i[0] = b; println(i); println(b in i); println(i.indexOf(b))
    println(arrayOf<String?>("a") .plus(b).toList()); println((arrayOf<Int?>(1) + b).toList())
    println((sequenceOf<String?>("a", null) + b).toList()); println((sequenceOf<String?>("a", null) - b).toList())
    println((sequenceOf<Int?>(1, null) - b).toList())
    val it: Iterable<String?> = xs; println(it + b); println(it - b)
    println(listOf(b)); println(listOf<String?>(b)); println(listOf<String?>("x", b)); println(mutableListOf<Int?>(b))
    val d = ArrayDeque<String?>(); d.add(b); d.addFirst(b); println(d); println(d + b); println(d - b); d -= b; println(d)
    val p: Pair<String?, Int?> = Pair(b, b); println(p)
    println(mapOf<Int, String?>(1 to b)); val mm = mutableMapOf<Int, String?>(); mm[1] = b; mm.put(2, b); println(mm.size); println((mm + (3 to b)).size)
    println(listOf(1, null, 2).filter { it == b }); val a: Any? = b; println(a)
    println(setOf(1, 2).plus(3).size); println(listOf<List<Int>?>(null) + b); println(listOf<Any?>(1) + b); println(listOf<Any?>(1, null) - b)
}
