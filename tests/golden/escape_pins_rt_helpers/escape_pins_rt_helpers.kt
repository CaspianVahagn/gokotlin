// P-358: the escape pins of the rt nil-check helpers (rt.NotNil, rt.NotNilSlice, rt.NotNilMap, rt.NotNilPtr) and of rt.Opt at a Go boundary.
// The operand of `x!!` is tested against nil where it is: it does not escape and is not converted to `any` (P-331, P-348). The .escape file pins
// each construct, so a helper that starts to allocate (or a lowering that boxes the operand) fails goldenTest.

class Node(val id: Int)

value class Segment(val start: Int, val stop: Int)

fun sumBytes(p: ByteArray?): Int {
    var sum = 0
    for (b in p!!) sum += b
    return sum
}

fun firstOf(xs: List<String>?): String = xs!![0]

fun lookup(m: Map<String, Int>?, k: String): Int = m!![k] ?: 0

fun hasKey(s: Set<String>?, k: String): Boolean = k in s!!

fun idOf(n: Node?): Int = n!!.id

fun grow(xs: MutableList<Int>?): Int {
    val list = xs!!
    list.add(list.size)
    return list.size
}

// rt.Opt: a `Segment?` result is a value with a present flag, no box
fun find(xs: List<Segment>, start: Int): Segment? {
    for (s in xs) if (s.start == start) return s
    return null
}

// the boundary of a function type keeps the box of the value (D12): the pin for it is positive
fun applySeg(s: Segment?, f: (Segment?) -> Int): Int = f(s)

fun main() {
    println(sumBytes(byteArrayOf(1, 2, 3)))
    println(firstOf(listOf("a", "b")))
    println(lookup(mapOf("k" to 4), "k"))
    println(hasKey(setOf("x"), "x"))
    println(idOf(Node(3)))
    println(grow(mutableListOf(7, 8)))
    val hit = find(listOf(Segment(1, 4), Segment(5, 8)), 5)
    println(hit?.stop)
    println(applySeg(hit) { if (it == null) -1 else it.stop })
    try {
        sumBytes(null)
    } catch (e: NullPointerException) {
        println("npe: ByteArray")
    }
    try {
        idOf(null)
    } catch (e: NullPointerException) {
        println("npe: class")
    }
}
