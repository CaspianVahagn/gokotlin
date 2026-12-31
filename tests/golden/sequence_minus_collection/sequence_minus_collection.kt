// P-873: `sequence - collection` is lazy: the right side is read when the sequence is walked, at each walk
class Src(val n: Int) : Iterable<Int> { override fun iterator(): Iterator<Int> { println("walk $n"); return listOf(n, n + 1).iterator() } }
class H { val gone = mutableListOf(1); var ro = listOf(1); val set = mutableSetOf(1); val dq = ArrayDeque(listOf(1)) }
fun src(): Sequence<Int> = sequence1()
fun sequence1() = generateSequence(1) { println("next $it"); if (it < 4) it + 1 else null }
fun <T> gen(a: Sequence<T>, b: List<T>) = a - b
fun <T> genAll(a: Sequence<T>, b: Iterable<T>, c: Sequence<T>, d: Array<T>, e: Set<T>) = listOf((a - b).toList(), (a - c).toList(), (a - d).toList(), (a - e).toList())
inline fun <T> inl(a: Sequence<T>, b: MutableList<T>, f: (T) -> Unit): Sequence<T> { b.forEach(f); return a - b }
fun two(): MutableList<Int> { println("two"); return mutableListOf(2) }
fun main() {
    val a = src()
    val gone = mutableListOf(1)
    val s = a - gone
    println("made"); println(s.toList()); gone.add(3); println(s.toList()); gone.clear(); println(s.toList())
    println(s.first())
    val h = H(); val t = sequenceOf(1, 2, 3, 4) - h.gone; h.gone += 2; println(t.toList())
    val t2 = sequenceOf(1, 2, 3, 4) - h.set; h.set += 3; println(t2.toList())
    val t3 = sequenceOf(1, 2, 3, 4) - h.dq; h.dq += 4; println(t3.toList())
    val t4 = sequenceOf(1, 2, 3, 4) - h.ro; h.ro = listOf(4); println(t4.toList())
    val t5 = sequenceOf(1, 2) - Src(2); println("t5"); println(t5.toList()); println(t5.toList())
    val t6 = sequenceOf(1, 2, 3) - Src(2).asSequence(); println("t6"); println(t6.toList()); println(t6.count())
    val arr = arrayOf(1, 2); val t7 = sequenceOf(1, 2, 3) - arr; arr[0] = 3; println(t7.toList())
    var v = listOf(1); val t8 = sequenceOf(1, 2, 3) - v; v = listOf(2); println(t8.toList()); println(v)
    var sv = sequenceOf(1, 2, 3); sv -= listOf(1); sv -= setOf(3); println(sv.toList())
    // the right side grows while the sequence is walked
    val seen = mutableListOf<Int>(); val u = sequenceOf(1, 1, 2, 2).onEach { } - seen; println(u.toList())
    val seen2 = mutableListOf(9); val u2 = (sequenceOf(1, 1, 2, 2) - seen2).onEach { seen2.add(it) }; println(u2.toList())
    val seen3 = mutableSetOf<Int>(); val u3 = (sequenceOf(1, 1, 2, 2) - seen3).onEach { seen3.add(it) }; println(u3.toList())
    val seen4 = mutableSetOf(9); val u4 = (sequenceOf(1, 1, 2, 2) - seen4).onEach { seen4.add(it) }; println(u4.toList())
    val e = sequenceOf(1, 2) - emptyList(); println(e.toList()); println((sequenceOf(1, 2) - emptySequence()).toList()); println((sequenceOf(1, 2) - emptyArray<Int>()).toList()); println((sequenceOf(1, 2) - emptySet()).toList())
    println(gen(sequenceOf("a", "b"), listOf("a")).toList())
    println(genAll(sequenceOf("a", "b", "c", "d"), listOf("a"), sequenceOf("b"), arrayOf("c"), setOf("d")))
    println(inl(sequenceOf(1, 2, 3), mutableListOf(2)) { println("f$it") }.toList())
    val w = sequenceOf(1, 2) - two(); println("w"); println(w.toList()); println(w.toList())
    println((generateSequence(1) { it + 1 } - listOf(1, 3)).take(3).toList())
    val once = listOf(1, 2).iterator().asSequence(); val o = sequenceOf(1, 2, 3) - once; println(o.toList()); try { println(o.toList()) } catch (x: IllegalStateException) { println(x.message) }
    println(sequenceOf(1, 2, 3).minus(listOf(3)).minus(setOf(2)).toList()); println((sequenceOf(1, 2, 3) - (sequenceOf(1, 2) - 1)).toList())
    println((sequenceOf(1, null, 2) - listOf(null)).toList()); println((sequenceOf<Int?>(1, null) - null).toList())
}
