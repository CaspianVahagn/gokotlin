// P-857: `a + b` of two sequences whose elements have another type than those of the result: the narrower one is converted lazily
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side; override fun toString() = "Sq($side)" }
class Ci(val r: Int) : Shape { override fun area() = 3 * r; override fun toString() = "Ci($r)" }

fun <T> join(a: Sequence<T>, b: Sequence<T>): Sequence<T> = a + b
fun <T> withNull(a: Sequence<T?>): Sequence<T?> = a + null
fun <T> orNull(a: Sequence<T>, b: Sequence<T?>): Sequence<T?> = a + b
inline fun <T> joinInline(a: Sequence<T>, b: Sequence<T>): Sequence<T> = a + b

fun main() {
    val a = sequenceOf(1, 2)
    val b: Sequence<Any> = sequenceOf("x")
    println((a + b).toList())
    println((b + a).toList())
    println((a + "x").toList())
    println((b + 5).toList())
    println((a + sequenceOf("y")).toList())
    println(a.plusElement("z").toList())
    println(b.plusElement(3).toList())
    println((a + listOf("l", 2.5)).toList())
    println((a + listOf<Any>("l")).toList())
    println((b + listOf(1, 2)).toList())
    println((a + setOf("s")).toList())
    println((b + setOf(7)).toList())
    println((a + arrayOf("q")).toList())
    println((b + arrayOf(8)).toList())
    val it: Iterable<Any> = listOf("it")
    println((a + it).toList())
    val iti: Iterable<Int> = listOf(9)
    println((b + iti).toList())
    val n: Sequence<Int?> = sequenceOf(null, 4)
    println((a + n).toList())
    println((n + a).toList())
    println((a + null).toList())
    println((n + 3).toList())
    println((a + listOf(null, 3)).toList())
    println((n + listOf(3)).toList())
    println((n + setOf(3)).toList())
    val sq = sequenceOf(Sq(1), Sq(2))
    val sh: Sequence<Shape> = sequenceOf(Ci(1))
    println((sq + sh).sumOf { it.area() })
    println((sh + sq).sumOf { it.area() })
    println((sq + Ci(5)).toList())
    println((sh + Sq(5)).toList())
    println((sq + sequenceOf(Ci(6))).toList())
    println((sq + listOf(Ci(6))).toList())
    println((sh + listOf(Sq(6))).toList())
    val sqn: Sequence<Sq?> = sequenceOf(Sq(1), null)
    println((sqn + sh).toList().map { it == null })
    println((sh + sqn).toList().map { it == null })
    println((sq + null).toList().map { it == null })
    val r: Sequence<Any?> = a + n
    println(r.toList())
    val rr: Sequence<Any?> = sqn + sq
    println(rr.toList().map { it == null })
    println(join(a, b).toList())
    println(join(b, a).toList())
    println(join(sq, sh).toList())
    println(withNull<Sq?>(sq).toList())
    println(orNull(sq, sqn).toList())
    println(joinInline(a, b).toList())
    println(joinInline(sq, sh).toList())
    println(joinInline(b, a).toList())
    val l: Sequence<List<Any>> = sequenceOf(listOf("p"))
    println((sequenceOf(listOf(1)) + l).toList())
    println((l + sequenceOf(listOf(1))).toList())
    println((a + b + n).toList())
    println((a - 1 + b).toList())
    println((a.map { it * 2 } + b.filter { it != 1 }).toList())
}
