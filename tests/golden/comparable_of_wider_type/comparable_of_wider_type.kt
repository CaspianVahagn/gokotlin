// P-856: the `compareTo` of the value takes a supertype of what it is compared with; before, a ClassCastException or, for a value class, the order of its number
open class Base(val n: Int) : Comparable<Base> {
    override fun compareTo(other: Base) = n - other.n
    override fun toString() = "b$n"
}

class Derived(n: Int) : Base(n)

interface Ranked : Comparable<Ranked> {
    val rank: Int
    override fun compareTo(other: Ranked) = rank - other.rank
}

@JvmInline
value class Golf(val score: Int) : Ranked {
    override val rank get() = -score
}

class Player(override val rank: Int) : Ranked

class Anything(val n: Int) : Comparable<Any?> {
    override fun compareTo(other: Any?) = if (other == null) 100 else if (other is Int) n - other else 50
}

fun <T : Comparable<T>> larger(a: T, b: T) = if (a > b) a else b
fun <T> order(c: Comparable<T>, t: T) = c.compareTo(t)

fun main() {
    val base: Comparable<Derived> = Base(3)
    println("${base.compareTo(Derived(1))} ${base < Derived(4)} ${order(base, Derived(5))} ${order(Derived(1), Derived(2))}")
    println("${larger(Derived(1), Derived(2))} ${listOf(Derived(3), Derived(2)).sorted()} ${listOf(1, 2).sortedBy { Derived(-it) }} ${maxOf(Derived(1), Derived(5))}")

    val golf: Comparable<Golf> = Golf(1)
    println("${golf.compareTo(Golf(3))} ${order(Golf(1), Golf(3))} ${larger(Golf(1), Golf(3))} ${listOf(Golf(1), Golf(3), Golf(2)).sorted()}")
    val ranked: Comparable<Ranked> = Golf(1)
    println("${ranked < Player(0)} ${Player(2) > Golf(1)}")

    val int: Comparable<Int> = Anything(4)
    val orNull: Comparable<Int?> = Anything(4)
    val two: Int? = 2
    val none: Int? = null
    println("${int.compareTo(3)} ${int < 5} ${orNull.compareTo(two)} ${orNull.compareTo(none)} ${orNull.compareTo(null)}")
    val list: Comparable<List<Int>?> = Anything(4)
    val noList: List<Int>? = null
    println("${list.compareTo(noList)} ${list.compareTo(emptyList())} ${order(list, noList)}")
}
