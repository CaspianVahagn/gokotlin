// P-862: a bound of a range that never completes: the range is evaluated, its first bound first, and the loop does not run
fun f(n: Int): Int { for (i in 1..return n) println(i) }
fun g(n: Int): Int { for (i in 1..(return n)) println(i); return 3 }
fun h(xs: List<Int>): Int { for (x in xs) { for (i in 1..(if (x > 1) break else 2)) println("$x $i") }; return 1 }
fun stop(): Nothing = throw IllegalStateException("x")
fun t(f: () -> Unit) { try { f() } catch (e: IllegalStateException) { println("caught ${e.message}") } }
fun side(s: String, n: Int): Int { println(s); return n }
fun main() {
    val n = "abc".length
    t { for (i in 1..error("x")) println(i) }
    t { for (i in 1..(if (n > 5) 3 else stop())) println(i) }
    t { for (i in 1..(if (n > 2) 3 else stop())) println(i) }
    t { for (i in 1 until stop()) println(i) }
    t { for (i in 1..<stop()) println(i) }
    t { for (i in stop() downTo 1) println(i) }
    t { for (i in 5 downTo stop()) println(i) }
    t { for (i in side("first", 1)..stop()) println(i) }
    t { for (i in 1..stop() step 2) println(i) }
    t { for (c in 'a'..stop()) println(c) }
    t { println((1..stop()).toList()) }
    t { println(2 in 1..stop()) }
    t { for (i in 1..(null ?: stop())) println(i) }
    t { for (i in 1L..stop()) println(i) }
    println("end")
    println(f(3)); println(g(4)); println(h(listOf(1, 2, 3)))
}
