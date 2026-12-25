// P-497: the collection functions on a range written at the call and on a local `val` of one: a counting loop, no list and no range value
fun squares(n: Int) = (1..n).map { it * it }

fun evens(n: Int) = (0 until n).filter { it % 2 == 0 }.sumOf { it }

fun countdown(n: Int) = (n downTo 1).joinToString("-")

fun main() {
    println(squares(4))
    println(evens(10))
    println(countdown(3))
    println((1..4).reduce { a, b -> a * b })
    println((1..10 step 3).toList())
    println((1..5).partition { it % 2 == 0 })
    println((1..5).chunked(2))
    println((1..4).windowed(2))
    println((1..3).zip('a'..'c'))
    println((1..3).zip(listOf(1, 2)) { a, b -> a * b })
    println(listOf(1, 2, 3).zip(10 downTo 1))
    println((1..3).associateWith { it * 2 })
    println((1..3).flatMap { a -> (1..a).filter { it % 2 == 1 } })
    println((1..3).withIndex().toList())
    println((1..9 step 3).mapIndexed { i, x -> i * x })
    println((1..3) + 4)
    println((1..3) - 2)
    println((1..3).reversed().toList())
    println((1..3).toSet().size)
    println((1..4).average())
    println((1..4).elementAt(2))
    println((1..3).maxOf { -it })
    println((1..0).lastOrNull())
    println((1..0).toList())

    // widths and bounds
    println((Int.MAX_VALUE - 1..Int.MAX_VALUE).toList().size)
    println((1L..3L).sum())
    println((1L..3L).map { it * 2 })
    println(('a'..'e').joinToString(""))
    println(('a'..'e' step 2).toList())
    println(('e' downTo 'a').first())
    println((1u..3u).map { it * 2u })
    println((3u downTo 1u).toList())
    println((1UL..3UL).toList().size)
    println((3u downTo 0u).toList())
    println((UInt.MAX_VALUE - 1u..UInt.MAX_VALUE).count())
    println((0u..UInt.MAX_VALUE).take(2))
    println((Int.MIN_VALUE..Int.MAX_VALUE).first { it > Int.MIN_VALUE + 2 } == Int.MIN_VALUE + 3)
    println((Int.MIN_VALUE..Int.MAX_VALUE step Int.MAX_VALUE).toList().size)
    println((Long.MAX_VALUE - 3..Long.MAX_VALUE step 2).toList().size)
    println((0 until Int.MIN_VALUE).toList())

    // a local val: its bounds are read once, where it is declared
    var end = 3
    val r = 1..end
    end = 9
    println(r.map { it * 2 })
    println(r.sum() + r.first() + r.last() + r.count())
    val odd = r step 2
    println(odd.toList())
    val same = r
    println(same.reversed().toList())
    val total = { r.sum() }
    println(total())
    println((1..end).map {
        end = 0
        it
    }.size)
}
