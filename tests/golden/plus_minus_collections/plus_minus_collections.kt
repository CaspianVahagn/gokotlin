// P-873: `+` and `-` of a list, set, map, deque or `Iterable` and a sequence or array, `removeAll` and `retainAll`; the right side of `-` is read first
class Src(val n: Int) : Iterable<Int> { override fun iterator(): Iterator<Int> { println("walk $n"); return listOf(n, n + 1).iterator() } }
fun sq(n: Int) = sequenceOf(n, n + 1).onEach { println("read $it") }
fun l(): List<Int> { println("l"); return listOf(1, 2, 3) }
fun <T> gen(a: List<T>, b: Sequence<T>, c: Set<T>) = listOf<Any>(a + b, a - b, (c + b).size, (c - b).size)
fun <T> flat(a: Collection<T>, b: Sequence<T>, c: Array<T>) = listOf(a + b, a - b, a + c, a - c)
fun main() {
    println(l() + sq(3)); println(l() - sq(2)); println(Src(1) + sq(2)); println(Src(1) - sq(2)); println(Src(1) - Src(2)); println(Src(1) + Src(2))
    println(Src(1) + arrayOf(7)); println(Src(1) - arrayOf(1)); println((setOf(1) + sq(5)).sorted()); println(setOf(5, 7) - sq(5))
    println(listOf(listOf(1)) + listOf(2)); println(listOf(listOf(1)) + listOf(listOf(2))); println(listOf(listOf(1), 2) - listOf(2)); println(listOf<Any>("a") + sequenceOf(1).map { it }); println(listOf<Any>("a", 1) - sequenceOf(1))
    val any: List<Any> = listOf(1, "b"); println(any + sequenceOf("c")); println(any - sequenceOf<Any>("b")); println(any + arrayOf("z")); println(any - arrayOf("b"))
    println(listOf(1) + emptySequence()); println(listOf(1) - emptySequence()); println(listOf(1) + emptyList()); println(emptyList<Int>() + sequenceOf(1)); println(listOf<Int>() - sequenceOf(1))
    println(listOf(1, null) + sequenceOf(null)); println(listOf(1, null) - sequenceOf(null)); println(listOf(1, 2) + null); println(listOf<Any?>(null) - sequenceOf(null))
    println(gen(listOf("a"), sequenceOf("a", "b"), setOf("a"))); println(flat(listOf(1, 2), sequenceOf(2), arrayOf(1)))
    println(setOf(1, 2).plusElement(2).size); println(setOf(1, 2).minusElement(2)); println(setOf(listOf(1)).plusElement(listOf(1)).size); println(listOf(listOf(1)).plusElement(listOf(2))); println(listOf(listOf(1), listOf(2)).minusElement(listOf(2)))
    val ml = mutableListOf(1, 2, 3, 2); println(ml.removeAll(sequenceOf(2, 9))); println(ml); println(ml.removeAll(sequenceOf(9))); println(ml.retainAll(ml.asSequence().filter { it > 1 })); println(ml); println(ml.retainAll(emptySequence())); println(ml)
    ml += sequenceOf(4, 5); ml -= sequenceOf(4); println(ml); ml += ml; println(ml); ml -= ml; println(ml)
    val ms = mutableSetOf(1, 2, 3); println(ms.removeAll(ms.asSequence().filter { it < 2 })); println(ms.retainAll(sequenceOf(3, 4))); println(ms); println(ms.retainAll(sequenceOf(3))); ms.removeAll(ms); println(ms)
    val d = ArrayDeque(listOf(1, 2, 3, 2, 5)); d.addFirst(0); println(d.removeAll(listOf(2))); println(d); println(d.retainAll { println("p$it"); it != 3 }); println(d); println(d.removeAll { it > 9 }); println(d.retainAll(arrayOf(5, 0))); println(d); d.addLast(8); println(d)
    println(mapOf(1 to "a") + listOf(1 to "b", 2 to "c", 2 to "d")); println((mapOf(1 to "a", 2 to "b", 3 to "c") - sequenceOf(1, 2))); println(mapOf(1 to "a") - arrayOf(1)); println((mapOf(1 to "a") + sequenceOf(1 to "z"))); println(mapOf(1 to "a") + arrayOf(1 to "q")); println(emptyMap<Int, Int>() + listOf(1 to 1))
    val lm = linkedMapOf(3 to 'c', 1 to 'a'); println((lm + listOf(3 to 'z')).size); println(lm - sequenceOf(3)); var vm = mapOf(1 to 1); vm += listOf(1 to 5); vm -= sequenceOf(7); println(vm)
    println((arrayOf(1) + setOf(2)).toList()); println((arrayOf(1) + ArrayDeque(listOf(1, 2))).toList()); println((arrayOf(1) + linkedSetOf(1, 2)).toList()); println((arrayOf(7) + linkedMapOf(1 to 2).values).toList()); println((arrayOf(1).plusElement(3)).size)
    val b1 = buildList { add(1); addAll(listOf(2, 3)); removeAll(listOf(3)); retainAll(setOf(1, 2)); this.remove(1) }; println(b1); 
    val b2 = buildSet { add("x"); removeAll(listOf("y")) }; println(b2)
    val b3 = buildList { addAll(b1); removeAll { it == 9 }; println(this + 5) }; println(b3)
    val unused = l() + sq(8); l() - sq(8); mapOf(1 to 2) + listOf(3 to 4); d.removeAll(listOf(1)); println("end")
    fun f(vararg xs: Int, ys: List<Int>) = ys + xs.asSequence() - xs.toList().asSequence()
    println(f(1, 2, ys = listOf(3)))
    val nn = listOf(1, 2).mapNotNull { null }; println(nn + sequenceOf(1)); println(listOf(1) - nn.asSequence()); println((sequenceOf(1) - nn).toList()); println(setOf(1) - nn.asSequence())
}
