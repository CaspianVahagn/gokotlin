// P-771: a `val` that takes the value of an inlined call converts it as `val x: B = a` does, when the call gives another Go type
interface Shape { fun area(): Int }
interface Named { val name: String }
data class Sq(val s: Int) : Shape, Named { override fun area(): Int = s * s; override val name get() = "sq$s" }
class Ci(val s: Int) : Shape { override fun area(): Int = 3 * s }
class Bag(val xs: List<Sq>) : Iterable<Sq> { override fun iterator(): Iterator<Sq> = xs.iterator() }
class Holder(val s: Shape?)

fun take(q: List<Shape>) = q.sumOf { it.area() }
fun sum(q: Iterable<Shape>) = q.sumOf { it.area() }
fun isNull(s: Shape?) = s == null
fun isNullAny(s: Any?) = s == null
inline fun <T> pick(xs: List<T>, p: (T) -> Boolean): T {
    for (x in xs) if (p(x)) return x
    throw NoSuchElementException("none")
}

fun collections() {
    val q: List<Shape> = mapOf(1 to listOf(Sq(2))).values.first()
    println("${take(q)} ${q[0].area()} ${q[0] is Sq}")
    val n: List<Int?> = mapOf(1 to listOf(5)).values.first()
    println(n[0])
    val b: Iterable<Shape> = mapOf(1 to Bag(listOf(Sq(3)))).values.first()
    println("${sum(b)} ${b.count()}")
    val i: Iterable<Int> = listOf(listOf(1, 2)).first { it.size > 1 }
    println(i.sum())
    // the same Go type: no copy
    val same: List<Int> = mapOf(1 to mutableListOf(5, 6)).values.first()
    println(same.size)
}

fun tuples() {
    val p: Pair<String, Int?> = mapOf(1 to ("x" to 1)).values.first()
    println("${p.first} ${p.second}")
    val c: Pair<String, Int?> = listOf("x" to 1, "y" to 2).maxByOrNull { it.second }!!
    println(c.second)
    val e: Map.Entry<String, Int?> = mapOf("x" to 1).entries.first()
    println(e.value)
    val s: Map.Entry<String, Shape> = mapOf("a" to Sq(2)).entries.first()
    println(s.value.area())
    val t: Triple<Any, Shape, String?> = pick(listOf(Triple(1, Sq(3), "z"))) { it.first == 1 }
    println("${t.first} ${t.second.area()} ${t.third}")
}

// null of a class reference is the nil interface, not a typed nil
fun nulls(xs: List<Sq>) {
    val none: Shape? = xs.firstOrNull { it.s > 5 }
    println("${none == null} ${isNull(none)} ${isNullAny(none)} ${Holder(none).s == null}")
    var v: Shape? = none
    println(v == null)
    v = Sq(1)
    println("${v == null} ${listOf<Shape?>(none).count { it == null }}")
    val number: Any? = listOf(1, 2).find { it > 5 }
    println("${isNullAny(number)} ${number is Int}")
    val two: Any? = listOf(1, 2).find { it > 1 }
    println("${isNullAny(two)} ${two == 2} ${listOf(number, two)}")
    if (two is Int) println(two + 1)
}

fun tests(xs: List<Sq>) {
    val s: Shape? = xs.firstOrNull { it.s > 1 }
    if (s is Sq) println(s.s)
    println((s as? Named)?.name)
    println(when (s) { is Ci -> "circle"; is Sq -> "square ${s.s}"; else -> "none" })
    val best: Shape = xs.maxByOrNull { it.s }!!
    if (best is Sq) println(best.s)
    val any: Any = pick(xs) { it.s == 1 }
    println("${any is Ci} ${any is Named} ${any == Sq(1)}")
}

fun main() {
    collections()
    tuples()
    nulls(listOf(Sq(1), Sq(2)))
    tests(listOf(Sq(1), Sq(2)))
}
