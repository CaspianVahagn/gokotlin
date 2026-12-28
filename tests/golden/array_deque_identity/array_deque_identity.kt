class H(var p: ArrayDeque<Int>)
fun <T> same(a: T, b: T) = a === b
fun main() {
    val a = ArrayDeque(listOf(1)); val b = ArrayDeque(listOf(1))
    println(a === a); println(a === b); println(a !== b)
    val h = H(a); val r = h.p; println(r === a); println(r !== h.p)
    println(same(a, a)); println(same(a, b)); println(a == b)
    val n: ArrayDeque<Int>? = a; println(n === a); println(n === null)
    val e = ArrayDeque<String>(); val f = ArrayDeque<String>(); println(e === f); println(e === e)
    val s = LinkedHashSet<Int>(); println(s === s); val m = linkedMapOf(1 to 2); println(m === m)
    val z = lazy { 1 }; println(z === z)
    val sq = sequenceOf(1); println(sq === sq)
    val it = listOf(1).iterator(); println(it === it)
}
