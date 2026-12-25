// P-496: an `if` / `when` typed `Unit` whose every branch ends is the end of its block
fun fail(): Nothing = throw IllegalStateException("f")
fun a1(n: Int): Int { when (n) { 1 -> println(listOf<Any>(fail())); 2 -> return 2; else -> println(listOf<Any>(fail())) }; return 4 }
fun a2(n: Int): Int { if (n == 1) println(listOf<Any>(fail())) else if (n == 2) return 5 else throw IllegalStateException("z"); return 4 }
fun a3(xs: List<Int>): Int { for (x in xs) { if (x == 1) continue else break; println("dead") }; return 1 }
fun a4(o: Any): Int { when (o) { is Int -> println(listOf<Any>(fail())); is String -> return 2; else -> return 3 }; return 4 }
fun a5(n: Int) { when (n) { 1 -> println(listOf<Any>(fail())); else -> return }; println("dead") }
fun a6(n: Int): Int = run { if (n == 1) println(listOf<Any>(fail())) else return 6; 7 }
fun h(name: String, f: () -> Any?) { try { println("$name ${f()}") } catch (e: IllegalStateException) { println("$name ! ${e.message}") } }
fun main() {
    for (n in 1..3) { h("a1") { a1(n) }; h("a2") { a2(n) }; h("a5") { a5(n) }; h("a6") { a6(n) } }
    h("a3") { a3(listOf(1, 2, 3)) }; h("a4") { a4(1) }; h("a4") { a4("") }; h("a4") { a4(1.5) }
}
