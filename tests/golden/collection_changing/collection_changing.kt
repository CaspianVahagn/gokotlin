data class P(val n: Int)
class Box(val d: ArrayDeque<Int>)

fun kind(e: Exception): String = when (e) {
    is NoSuchElementException -> "NoSuch"
    is UnsupportedOperationException -> "Unsupported"
    is IndexOutOfBoundsException -> "Index"
    is IllegalStateException -> "State"
    is IllegalArgumentException -> "Argument"
    else -> "other"
}

fun attempt(f: () -> Any?) {
    try { println(f()) } catch (e: Exception) { println(kind(e)) }
}

fun consume(xs: MutableList<Int>) {
    val it = xs.iterator()
    while (it.hasNext()) if (it.next() % 2 == 0) it.remove()
}

fun show(xs: Iterable<Int>) = println(xs.joinToString())

fun maxOf2(d: ArrayDeque<Int>?): Int = d?.maxOrNull() ?: -1

fun main() {
    val xs = mutableListOf(1, 2, 3, 4)
    println(xs.removeFirst())
    println(xs.removeLast())
    println(xs)
    val empty = mutableListOf<Int>()
    attempt { empty.removeFirst() }
    attempt { empty.removeLast() }
    println(empty.removeFirstOrNull())
    println(empty.removeLastOrNull())
    xs.addAll(1, listOf(7, 8))
    println(xs)
    xs.addAll(xs)
    println(xs)
    xs.addAll(2, xs)
    println(xs)
    println(xs.removeAll(listOf(7)))
    println(xs.removeAll(listOf(100)))
    println(xs)
    println(xs.retainAll(setOf(2, 3)))
    println(xs)
    println(xs.removeAll(xs))
    println(xs)
    val ys = mutableListOf(1, 2, 3)
    ys.reverse()
    println(ys)
    val alias = ys
    ys.fill(5)
    println(alias)
    ys.addAll(sequenceOf(1, 2))
    println(ys)
    println(ys.addAll(emptySequence<Int>()))
    ys.plusAssign(setOf(9))
    println(ys)
    val own: Iterable<Int> = listOf(4).asIterable()
    ys.addAll(own)
    println(ys)
    ys += setOf(10)
    println(ys)
    val zs = mutableListOf(1, 2, 3, 4, 5, 6)
    consume(zs)
    println(zs)
    val li = zs.listIterator()
    while (li.hasNext()) {
        val x = li.next()
        li.set(x * 10)
        if (x == 3) li.add(99)
    }
    println(zs)
    while (li.hasPrevious()) {
        if (li.previous() == 99) li.remove()
    }
    println(zs)
    attempt { zs.iterator().remove() }
    for (v in zs.listIterator(1)) print("$v ")
    println()
    val ps = mutableListOf(P(1), P(2), P(1))
    ps.removeAll(listOf(P(1)))
    println(ps)
    val s = mutableSetOf(1, 2, 3, 4)
    println(s.removeAll { it > 2 })
    println(s.retainAll { it > 1 })
    println(s)
    println(s.addAll(sequenceOf(5, 6)))
    println(s.addAll(listOf(5)))
    println(s.sorted())
    println(buildSet { add(3); add(3); add(4) }.size)
    val m = hashMapOf("a" to 1)
    m += "b" to 2
    m -= "a"
    println(m)
    m.putAll(listOf("c" to 3, "c" to 4))
    m.putAll(arrayOf("d" to 5))
    m.putAll(sequenceOf("e" to 6))
    println(m.keys.sorted())
    println(m.getOrElse("c") { 0 })
    println(m.getOrElse("z") { 0 })
    val it = m.iterator()
    var total = 0
    while (it.hasNext()) total += it.next().value
    println(total)

    val d = ArrayDeque<Int>()
    println(d.isEmpty())
    println(d)
    attempt { d.first() }
    attempt { d.removeFirst() }
    attempt { d.removeLast() }
    attempt { d[0] }
    println(d.firstOrNull())
    println(d.removeFirstOrNull())
    println(d.lastOrNull())
    for (i in 1..20) { d.addLast(i); d.addFirst(-i) }
    println(d.size)
    println(d)
    repeat(30) { d.removeFirst() }
    println(d)
    for (i in 21..40) d.addLast(i)
    println(d)
    println(d[0] + d[d.size - 1])
    d[1] = 1000
    d.add(2, 77)
    println(d)
    println(d.removeAt(2))
    println(d.remove(1000))
    println(d.remove(1000))
    println(d.indexOf(21))
    println(21 in d)
    println(1234 in d)
    for (v in d) if (v > 38) print("$v ")
    println()
    println(d.map { it * 2 }.take(3))
    println(d.filter { it % 10 == 0 })
    println(d.sum())
    println(d.maxOrNull())
    println(d.toList().size)
    println(d.sorted().first())
    show(d)
    println(maxOf2(d))
    println(maxOf2(null))
    d.clear()
    println(d.size)
    d += 5
    d.addAll(listOf(6, 7))
    d.add(8)
    println(d)
    println(d == ArrayDeque(listOf(5, 6, 7, 8)))
    println(d != ArrayDeque(listOf(5, 6, 7)))
    println(ArrayDeque(setOf(1)))
    println(listOf(d, ArrayDeque<Int>(4)))
    println(d.hashCode() == listOf(5, 6, 7, 8).hashCode())
    println("$d")
    println(Box(d).d.removeLast())
    val q = ArrayDeque(listOf(P(1), P(2)))
    println(q.indexOf(P(2)))
    println(q)
    val dn = ArrayDeque<Int?>()
    dn.add(null)
    dn.add(1)
    println(dn)
    println(dn.removeFirst())
    for ((i, v) in d.withIndex()) print("$i=$v ")
    println()
    addAllAndOperators()
    viewsOfItself()
    liveSources()
}

data class K(val a: Int)
fun <T> ioob(f: () -> T): String = try { f().toString() } catch (e: IndexOutOfBoundsException) { "IOOB" }
fun say(s: String, v: Int): Int { print("$s "); return v }
fun recv(l: MutableList<Int>): MutableList<Int> { print("recv "); return l }
fun elems(): List<Int> { print("elems "); return listOf(8) }
// addAll as a value and of a set (P-560); `+=` / `-=` of every collection type
fun addAllAndOperators() {
    val c = mutableListOf(1, 2)
    println(c.addAll(0, listOf(3)))
    println(c.addAll(c.size, emptyList()))
    println(ioob { c.addAll(9, listOf(1)) })
    println(ioob { c.addAll(9, emptyList<Int>()) })
    println(ioob { c.addAll(-1, emptyList<Int>()) })
    val x = c.addAll(1, c); println(x); println(c)
    val y = if (c.addAll(0, setOf(100))) "yes" else "no"; println(y); println(c)
    println(listOf(1).map { c.addAll(it, listOf(it)) })
    println(recv(c).addAll(say("index", 1), elems())); println(c)
    val l = mutableListOf(0)
    l.addAll(setOf(1)); println(l)
    println(l.addAll(setOf(2))); println(l.addAll(emptySet<Int>())); println(l)
    println(l.addAll(1, setOf(7))); println(l.addAll(0, emptySet<Int>())); println(ioob { l.addAll(20, emptySet<Int>()) }); println(l)
    val m0 = mapOf(5 to 1); l.addAll(m0.keys); println(l)
    val arr = arrayOf(4, 5); println(l.addAll(arr)); println(l.addAll(emptyArray<Int>())); println(l.addAll(arrayOf(6))); println(l)
    val wide: MutableList<Any> = mutableListOf("a"); println(wide.addAll(arrayOf(1))); println(wide.addAll(setOf("s"))); println(wide)
    println(l.addAll(sequenceOf(9))); println(l.addAll(emptySequence<Int>()))
    val it: Iterable<Int> = listOf(3); println(l.addAll(it)); println(l)
    l.addAll(arr); l += listOf(1, 2); l += setOf(3); l += arrayOf(4); l += sequenceOf(5); l += it; l += 6; println(l)
    l -= listOf(1, 2); println(l); l -= setOf(3); println(l); l -= arrayOf(4); println(l); l -= sequenceOf(5); println(l); l -= it; println(l); l -= 6; println(l)
    l -= l; println(l)
    val l2 = mutableListOf(1, 2); l2 += l2; println(l2)
    val s = mutableSetOf(1, 2, 3, 4, 5, 6, 7, 8)
    s -= listOf(1); s -= setOf(2); s -= arrayOf(3); s -= sequenceOf(4); s -= it; s -= 5; println(s.sorted())
    s += listOf(10); s += setOf(11); s += arrayOf(12); s += sequenceOf(13); s += it; s += 14; println(s.sorted())
    println(s.addAll(it)); println(s.addAll(listOf(99))); println(s.addAll(arrayOf(98))); println(s.addAll(sequenceOf(97))); println(s.addAll(setOf(97)))
    s -= s; println(s)
    s += listOf(1, 2); s += s; println(s.sorted()); println(s.removeAll(s)); println(s)
    val h = mutableSetOf(listOf(1), listOf(2), listOf(3), listOf(4)); h -= h; println(h)
    h += listOf(listOf(1), listOf(2), listOf(3)); h.removeAll(h); println(h.size)
    val ks = mutableSetOf(K(1), K(2), K(3)); val kl = mutableListOf<K>(); println(kl.addAll(ks)); println(kl.map { k -> k.a }.sorted()); ks -= ks; println(ks.size)
    val m = mutableMapOf(1 to 1, 2 to 2, 3 to 3, 4 to 4, 5 to 5, 6 to 6)
    m -= listOf(1); m -= setOf(2); m -= arrayOf(3); m -= sequenceOf(4); println(m)
    m += arrayOf(1 to 2); m += sequenceOf(2 to 3); m += listOf(3 to 4); m += 4 to 5; m += mapOf(7 to 7); println(m)
    m -= m.keys; println(m)
    m.putAll(listOf(1 to 1)); m.putAll(arrayOf(2 to 2)); m.putAll(sequenceOf(3 to 3)); m.putAll(mapOf(4 to 4)); m.putAll(m); println(m)
}

/** Reads the live list and gives up after ten elements, so that a loop that appends to what it walks ends. */
class Capped(private val xs: MutableList<Int>) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var i = 0
        override fun hasNext() = i < xs.size && i < 10
        override fun next(): Int = xs[i++]
    }
}

// the argument is a view of the receiver: its elements are taken once, before the first change
fun viewsOfItself() {
    val l = mutableListOf(1, 2)
    println(l.addAll(Capped(l)))
    println(l)
    l += Capped(l)
    println(l.size)
    l -= Capped(l)
    println(l)
    l.addAll(listOf(1, 2))
    l.addAll(l.asSequence().take(10))
    l += l.asSequence().map { it + 10 }.take(10)
    println(l)
    l -= l.asSequence().take(10)
    println(l)
    val s = mutableSetOf(1, 2)
    println(s.addAll(s.asSequence().take(10)))
    println(s.sorted())
    // which elements a walk gives that adds new ones to its own set or map is not defined (JVM: an exception): only that it ends
    s += s.asSequence().map { it + 10 }.take(10)
    println(s.size > 2)
    val d = ArrayDeque(listOf(1, 2))
    println(d.addAll(d.asSequence().take(10)))
    d += d.asSequence().take(10)
    println(d)
    val m = mutableMapOf(1 to 1, 2 to 2)
    m.putAll(m)
    m += m.entries.map { (it.key + 100) to it.value }
    println(m)
    m.putAll(m.asSequence().map { (it.key + 10) to it.value }.take(10))
    println(m.size > 4)
}

/** A view of the destination: the guarded `...To` walks come first, so that a walk that does not end stops the program before an unguarded one. */
fun liveSources() {
    var guard = 0
    fun bounded(x: Int): Int {
        if (guard++ > 50) error("runaway")
        return x
    }
    val l = mutableListOf(1, 2)
    val view: Iterable<Int> = l
    view.mapTo(l) { bounded(it) }
    view.filterTo(l) { bounded(it) > 1 }
    view.flatMapTo(l) { listOf(bounded(it)) }
    println(l)
    view.toCollection(l)
    println(l.size)
    val dq = ArrayDeque(listOf(1, 2))
    val dv: Iterable<Int> = dq
    guard = 0
    for (x in dv) dq.addLast(bounded(x))
    println(dq)

    // a sequence is added element by element: it may read the collection as it grows
    val a = mutableListOf(1)
    guard = 0
    a.addAll(generateSequence { if (a.size < 5 && guard++ < 50) a.size * 10 else null })
    println(a)
    a += generateSequence { if (a.size < 7 && guard++ < 50) a.size else null }
    println(a)
    val s = mutableSetOf(1)
    guard = 0
    s += generateSequence { if (s.size < 4 && guard++ < 50) s.size + 1 else null }
    println(s.sorted())
    val d = ArrayDeque(listOf(1))
    guard = 0
    d.addAll(generateSequence { if (d.size < 4 && guard++ < 50) d.size else null })
    println(d)
    val m = mutableMapOf(1 to 1)
    guard = 0
    m.putAll(generateSequence { if (m.size < 4 && guard++ < 50) (m.size + 1) to m.size else null })
    println(m)
    val log = StringBuilder()
    val k = mutableListOf<Int>()
    k.addAll(sequenceOf(1, 2, 3).map { log.append("${k.size} "); it })
    println(log)
    // `-=` reads an argument that is no collection first
    m -= m.asSequence().map { it.key }.filter { it <= m.size - 2 }
    println(m)
    k -= k.asSequence().filter { it < k.size }
    println(k)
}
