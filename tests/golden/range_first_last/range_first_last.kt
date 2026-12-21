// P-440: first / last / step / isEmpty() / count() of a range kept in a local val or written at the call are the bound arithmetic; a range is no Go value
var calls = 0

fun bound(tag: String, n: Int): Int {
    println("bound $tag")
    calls++
    return n
}

fun lbound(n: Long): Long {
    println("lbound")
    return n
}

fun cbound(c: Char): Char {
    println("cbound")
    return c
}

fun main() {
    // until with a stable bound: plain arithmetic, no temporary, no trace of the val
    val n = 5
    val r = 0 until n
    println("${r.first} ${r.last} ${r.step} ${r.isEmpty()} ${r.count()}")
    for (i in r) print(i)
    println()

    val closed = 1..n
    println("${closed.first} ${closed.last} ${closed.isEmpty()}")
    val down = n downTo 1
    println("${down.first} ${down.last} ${down.step} ${down.isEmpty()} ${down.count()}")

    // with a step, last is the last element reached (Kotlin's getProgressionLastElement)
    println((1..10 step 3).last)
    println((1..9 step 3).last)
    println((10 downTo 1 step 4).last)
    val stepped = 0 until 10 step 3
    println("${stepped.first} ${stepped.last} ${stepped.step} ${stepped.count()}")
    for (i in stepped) print("$i ")
    println()
    val m = 17
    val up4 = 2..m step 4
    println("${up4.last} ${up4.count()}")
    val back = m downTo 0 step 5
    println("${back.last} ${back.count()} ${back.step}")

    // empty ranges
    println((5 until 5).isEmpty())
    val empty = 5..1
    println("${empty.first} ${empty.last} ${empty.isEmpty()} ${empty.count()}")
    val emptyDown = 1 downTo 5
    println("${emptyDown.first} ${emptyDown.last} ${emptyDown.isEmpty()} ${emptyDown.count()}")
    val minUntil = 3 until Int.MIN_VALUE
    println("${minUntil.first} ${minUntil.last} ${minUntil.isEmpty()} ${minUntil.count()}")

    // indices: a string's length is read where it is used, a list's size once, at the val
    val s = "hello"
    println(s.indices.last)
    val idx = s.indices
    println("${idx.first} ${idx.last} ${idx.isEmpty()}")
    val xs = mutableListOf(1, 2, 3)
    val xi = xs.indices
    xs.add(4)
    println("${xi.last} ${xi.count()}")
    for (i in xi) print(xs[i])
    println()
    println("".indices.isEmpty())

    val rev = (0 until n).reversed()
    println("${rev.first} ${rev.last} ${rev.step}")

    // bounds with an effect: evaluated once, in order, where the val is
    val e = bound("a", 1)..bound("b", 3)
    println("after val")
    println("${e.first} ${e.last}")
    for (i in e) print(i)
    println()
    println(calls)
    // a bound that no read needs is still evaluated
    val onlyFirst = 0 until bound("c", 7)
    println(onlyFirst.first)
    // a var bound is the value it had at the val
    var limit = 3
    val lr = 0..limit
    limit = 10
    println("${lr.last} $limit")

    // Long and Char
    val longs = 1L..lbound(40L) step 7
    println("${longs.first} ${longs.last} ${longs.step} ${longs.count()}")
    val lmax = 0L..Long.MAX_VALUE
    println("${lmax.last} ${lmax.isEmpty()}")
    val letters = 'a'..'e'
    println("${letters.first} ${letters.last} ${letters.step} ${letters.count()}")
    val odd = 'a'..cbound('z') step 2
    println("${odd.last} ${odd.count()}")
    val abc = 'a' until 'd'
    println("${abc.last} ${abc.isEmpty()}")
    for (c in abc) print(c)
    println()

    // read in a lambda or a local function: only the bounds are captured
    val inner = 2 until n
    val show = { "${inner.first}-${inner.last}" }
    println(show())
    listOf(1).forEach { println(inner.count() + it) }
    fun width() = inner.last - inner.first
    println(width())

    // a range read inside the bound of another
    val shifted = r.first + 1..r.last
    println(shifted.count())

    // a val in a loop is evaluated on every iteration
    for (k in 1..3) {
        val upTo = 0..k * 2 step 2
        print("${upTo.last}/${upTo.count()} ")
    }
    println()
}
