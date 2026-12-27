// P-779: a range written as the operand of a cast to a supertype is the range that a `val r: Iterable<Int> = a..b` gets

fun lo(): Int {
    println("lo")
    return 1
}

fun hi(): Int {
    println("hi")
    return 3
}

fun main() {
    val r = (1..3) as Iterable<Int>
    println(r.count())
    println(r)
    println(r.map { it * 2 })

    val u = (0 until 4) as Iterable<Int>
    println(u.toList())
    val s = (1..9 step 3) as? Iterable<Int>
    println(s)
    val c = ('e' downTo 'a') as Iterable<Char>
    println(c.joinToString(""))
    val l = (1L..3L) as Iterable<Long>?
    println(l)
    val any = (1..3) as Iterable<Any>
    println(any.count())
    val p = (1..3) as IntProgression
    println("${p.first} ${p.last} ${p.step}")

    println(((1..3) as Iterable<Int>).toList())
    println(((1..3) as Iterable<Number>).count())
    println(((10 downTo 1 step 3) as IntProgression).last)
    println(2 in ((1..3) as Iterable<Int>))
    println(((1..3) as IntProgression) == (1..3 step 1))
    for (i in (1..3) as Iterable<Int>) print(i)
    println()

    // the bounds are evaluated once, in order
    val e = (lo()..hi()) as Iterable<Int>
    println("made")
    println(e.count())
    println(e.toList())
    for (i in (lo() until hi()) as Iterable<Int>) println(i)
}
