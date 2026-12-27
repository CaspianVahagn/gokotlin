// P-765: a type argument is the interface of the Kotlin type, whatever made the value (an rt.ComparatorFunc, an rt.SliceIterable, a class, a func literal)
class Key<V>(val value: V)
class Two<A, B>(val a: A, val b: B)
class Opt<T>(val v: T?)
fun <T> same(a: T, b: T): List<T> = listOf(a, b)
fun <T> wrap(x: T): Key<T> = Key(x)
fun <T> many(vararg xs: T): List<T> = xs.toList()
fun <T> T.boxed(): Key<T> = Key(this)
fun <T> order(c: Comparator<T>, a: T, b: T): Int = c.compare(a, b)

fun interface Check { fun ok(x: Int): Boolean }
class ByNeg : Comparator<Int> { override fun compare(a: Int, b: Int) = b - a }
class Up(var n: Int) : Iterator<Int> { override fun hasNext() = n > 0; override fun next() = n-- }
class Res(val n: Int) : AutoCloseable { override fun close() { println("close $n") } }
class Mine(m: String) : IllegalStateException(m)
fun negated(): Comparator<Int> = ByNeg()

// a property is declared at its type
val byId = compareBy<Int> { it }
val source: Iterable<Int> = listOf(1, 2)
val boom: Exception = IllegalStateException("x")
val positive = Check { it > 0 }
val numbers = sequence { yield(1); yield(2) }
var current = compareBy<Int> { it }
enum class Dir {
    UP { val c = compareBy<Int> { it }; override fun key() = Key(c) },
    DOWN { override fun key() = Key<Comparator<Int>>(reverseOrder()) };
    abstract fun key(): Key<Comparator<Int>>
}

fun comparators() {
    val c = compareBy<Int> { it }
    val a = Key(c)
    println(listOf(a, a).size)
    val d = c
    val ks: List<Key<Comparator<Int>>> = listOf(wrap(d), Key(compareBy { -it }), d.boxed(), Key(run { c }), c.let { Key(it) }, Key(byId))
    println(ks.map { it.value.compare(1, 2) })
    println(same(c, reverseOrder()).map { it.compare(1, 2) })
    println(many(c, negated()).size + many(c).size)
    val nested: List<Key<Key<Comparator<Int>>>> = listOf(Key(Key(c)), wrap(wrap(c)))
    println(nested.map { it.value.value.compare(1, 2) })
    var t = Two(c, 1)
    t = Two(negated(), 2)
    println(t.a.compare(1, 2))
    val os: List<Opt<Comparator<Int>>> = listOf(Opt(c), Opt(null))
    println(os.map { it.v?.compare(1, 2) })
    val ps: List<Pair<Comparator<Int>, Int>> = listOf(c to 1, Pair(negated(), 2))
    println(ps.map { it.first.compare(1, 2) })
    val ms = mutableListOf(c)
    ms.add(0, c); ms += negated()
    println(ms.map { it.compare(1, 2) })
    println(mutableMapOf("a" to negated()).getOrDefault("b", c).compare(1, 2))
    val own: Comparator<Int> = ByNeg()
    println(listOf<Key<Comparator<Int>>>(Key(own), wrap(own)).size)
    // nothing is inferred here: no type argument
    println(order(c, 1, 2))
    println(listOf(3, 1, 2).sortedWith(c))
    println(Dir.entries.map { it.key().value.compare(1, 2) })
}

fun variables() {
    var c = compareBy<Int> { it }
    println(c.compare(1, 2))
    c = negated()
    println(c.compare(1, 2))
    var e: Exception = IllegalStateException("a")
    println(e.message)
    e = IllegalArgumentException("b")
    println(e.message)
    var s = sequence { yield(1) }
    s = s.map { it + 1 }
    println(listOf(Key(s), Key(numbers)).map { it.value.toList() })
    current = reverseOrder()
    println(listOf(Key(current), Key(byId)).map { it.value.compare(1, 2) })
}

fun others() {
    val check = Check { it > 1 }
    val checks: List<Key<Check>> = listOf(Key(check), wrap(positive), Key(Check { it < 0 }))
    println(checks.map { it.value.ok(1) })
    val e: Exception = IllegalStateException("e")
    val m: Throwable = Mine("m")
    println(listOf<Key<Exception>>(Key(e), wrap(boom), Key<Exception>(Mine("n"))).map { it.value.message })
    println(listOf<Key<Throwable>>(Key(m), Key<Throwable>(e)).map { it.value.message })
    val i: Iterable<Int> = listOf(1, 2)
    println(listOf<Key<Iterable<Int>>>(Key(i), wrap(source), Key<Iterable<Int>>(setOf(3))).map { it.value.sum() })
    val up: Iterator<Int> = Up(2)
    println(listOf<Key<Iterator<Int>>>(Key(up), Key(listOf(5).iterator())).map { it.value.next() })
    val s = sequence { yield(3) }
    println(listOf<Key<Sequence<Int>>>(Key(s), wrap(s), Key(sequenceOf(1))).map { it.value.toList() })
    val r: AutoCloseable = Res(1)
    for (k in listOf<Key<AutoCloseable>>(Key(r), Key<AutoCloseable>(Res(2)))) k.value.close()
}

// the type argument is written although nothing else in the call needs it: the object made in the function is tested for it
fun <T> hidden(x: T): Any = Key(x)

fun tested() {
    val c = compareBy<Int> { it }
    println((hidden(c) as Key<Comparator<Int>>).value.compare(1, 2))
}

fun main() {
    tested()
    comparators()
    variables()
    others()
}
