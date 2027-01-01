interface Shape { val n: Int }
class Sq(override val n: Int) : Shape { override fun toString() = "Sq$n" }
data class P(val a: Int)
class Bag(private val xs: List<Int>) : Iterable<Int> {
    override fun iterator(): Iterator<Int> {
        println("iterator")
        return xs.iterator()
    }
}
class NullBag : Iterable<Nothing?> {
    override fun iterator(): Iterator<Nothing?> = object : Iterator<Nothing?> {
        var n = 0
        override fun hasNext() = n < 2
        override fun next(): Nothing? { n++; println("next $n"); return null }
    }
}
fun ints(): Iterable<Int> { println("ints"); return listOf(1, 2) }
fun <T> both(a: Iterable<T>, b: Iterable<T>): List<T> = a + b
inline fun <T> Iterable<T>.at(x: T): Int { for ((i, e) in withIndex()) if (e == x) return i; return -1 }
fun main() {
    val xs: Iterable<Int> = listOf(1)
    println("a " + (xs + null))
    val nn: Iterable<Nothing?> = listOf(null)
    println("b " + (nn + "a"))
    println("c " + (listOf(1) + nn))
    println("d " + (nn + 1))
    println("e " + (nn + Sq(1)))
    println("f " + (nn + P(1)))
    println("g " + (nn + nn))
    println("h " + (nn + null))
    val m: Iterable<Int> = mutableListOf(3, 4)
    println("i " + (m + null))
    val s: Iterable<Int> = setOf(5)
    println("j " + (s + null))
    println("k " + (Bag(listOf(7, 8)) + null))
    println("l " + (ints() + null))
    println("m " + (NullBag() + "x"))
    println("n " + (listOf("y") + NullBag()))
    val sq: Iterable<Sq?> = listOf(Sq(1), null)
    val sh: Shape = Sq(2)
    val mixed = sq + sh
    println("o " + mixed + (mixed[1] == null))
    val st: Iterable<String> = listOf("q")
    println("p " + (st + null) + ((st + null)[1] == null))
    val p: Iterable<P> = listOf(P(3))
    println("q " + (p + null))
    println("r " + (xs + "z"))
    println("s " + (xs + listOf(null, 2)))
    println("t " + (listOf<Int?>(null) + xs))
    println("u " + (xs - null))
    println("v " + (nn - "a"))
    println("w " + (nn - null))
    println("x " + both(xs, nn) + both(nn, xs))
    println("y " + nn.contains(null) + nn.indexOf(null) + nn.lastIndexOf(null))
    val an: Iterable<Any?> = nn + xs
    println("aa " + an)
    println("ab " + xs.at(null) + nn.at("a") + nn.at(null) + xs.at(1))
    for (x: Int? in xs) println("ac " + x + (x == null))
    for (x: String? in nn) println("ad " + x + (x == null))
    val sum = xs.fold<Int, Int?>(null) { a, b -> if (a == null) b else a + b }
    println("ae $sum")
    println("af " + xs.map<Int?, String> { if (it == null) "null" else "v$it" })
    println("ag " + xs.filter<Int?> { it != null } + nn.filter<String?> { it == null })
    println("ah " + xs.toCollection(mutableListOf<Int?>(null)) + nn.toCollection(mutableListOf<Int?>(2)))
    println("ai " + (xs.toMutableList<Int?>().also { it.add(null) }))
    println("aj " + (xs.zip(nn)) + xs.plus<Int?>(null).size)
    val db: Iterable<Double> = listOf(1.5)
    println("ak " + (db + null))
    println("al " + (xs.reduce<Int?, Int> { a, b -> (a ?: 0) + b }))
}
