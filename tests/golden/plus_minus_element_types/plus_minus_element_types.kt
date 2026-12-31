// P-873: `+`, `-`, `removeAll` and `retainAll` with data classes, own `equals`, null, value classes and a wider or narrower element type on the right side
interface Shape { fun area(): Int }
data class Sq(val side: Int) : Shape { override fun area() = side * side }
data class D(val a: Int)
class Q(val a: Int) { override fun equals(other: Any?) = other is Q && other.a == a; override fun hashCode() = a; override fun toString() = "Q$a" }
value class V(val a: Int)
fun <T> show(what: String, xs: Iterable<T>) = println("$what: ${xs.map { "$it" }.sorted()}")
fun main() {
    // data classes, whose sets are Go maps of key structs
    val ds = sequenceOf(D(1), D(2), D(2), D(3)); val dset = mutableSetOf(D(2)); val dl = ds.toList()
    val s1 = ds + dset; val s2 = ds - dset; dset += D(3); show("live +", s1.toList()); show("live -", s2.toList())
    show("list - set", dl - dset); show("list - seq", dl - sequenceOf(D(1))); show("set - seq", (setOf(D(1), D(2)) - sequenceOf(D(1))).toList()); show("set + seq", (dset + sequenceOf(D(9), D(3))).toList())
    show("map", (mapOf(D(1) to 1, D(2) to 2) - sequenceOf(D(1))).keys.toList()); show("array + set", (arrayOf(D(1)) + dset).toList())
    // a class with its own equals, lists
    val qs = setOf(Q(1), Q(2)); show("q", (sequenceOf(Q(1), Q(3)) - qs).toList()); show("q+", (sequenceOf(Q(1), Q(3)) + qs).toList()); show("q set", (qs - sequenceOf(Q(2))).toList())
    show("lists", (sequenceOf(listOf(1), listOf(2)) - setOf(listOf(1))).toList()); show("lists+", (listOf(listOf(1)) + sequenceOf(listOf(2))))
    // null, value classes
    show("null", listOf("a", null, "b", null) - sequenceOf(null)); show("null seq", (sequenceOf(1, null, 2) - arrayOf(null, 2)).toList());
    show("value", (sequenceOf(V(1), V(2)) - listOf(V(2))).toList().map { it.a }); show("value+", (listOf(V(1)) + sequenceOf(V(2))).map { it.a }); val vn: List<V?> = listOf(V(1), null); show("value?", (vn - sequenceOf(V(1))).map { it?.a })
    // the right side has a narrower element type
    val anys = listOf("x", 1, 2, 2); val ints = mutableListOf(2)
    show("list - ints", anys - ints); show("list - set", anys - setOf(1)); show("list - array", anys - arrayOf(1, 2)); show("list - seq", anys - sequenceOf(1)); show("list - deque", anys - ArrayDeque(ints))
    val w = anys.asSequence() - ints; ints += 1; show("seq - ints, live", w.toList()); show("seq - set", (anys.asSequence() - setOf(2)).toList()); show("seq - array", (anys.asSequence() - arrayOf(2)).toList())
    val ma = mutableListOf<Any>("x", 1, 2, 3); println(ma.removeAll(listOf(1))); println(ma.removeAll(setOf(2))); println(ma.retainAll(arrayOf("x"))); println(ma)
    val shapes: List<Shape> = listOf(Sq(1), Sq(2), Sq(1)); val sqs = listOf(Sq(1)); show("shapes", shapes - sqs); show("shapes set", shapes - setOf(Sq(2))); show("shapes seq", (shapes.asSequence() - sqs).toList()); show("shapes +", shapes + sqs.asSequence()); show("shape arrays", (arrayOf<Shape>(Sq(5)) + arrayOf(Sq(6))).toList())
    val dq = ArrayDeque<Any>(listOf("x", 1, 2)); dq.removeAll(arrayOf(1)); dq.retainAll(setOf(2)); println(dq); println(dq.removeAll(sequenceOf(2, 3))); println(dq)
    // the left side has a narrower element type
    show("ints - anys", ints - anys); show("ints + anys", ints + anys.asSequence()); show("sqs - shapes", sqs - shapes.asSequence()); show("seq", (sequenceOf(1, 7) - anys).toList())
    // an element, not a collection
    println((listOf(listOf(1)) + listOf(listOf(2))).size); println((listOf<Any>(1) + listOf(listOf(2))).size); println(listOf(listOf(1), listOf(2)).minusElement(listOf(1))); println(sequenceOf(listOf(1)).plusElement(listOf(2)).toList())
}
