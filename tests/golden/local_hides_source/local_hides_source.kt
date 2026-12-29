// P-813: a local whose own initializer, or the code that Go writes after its declaration, reads the variable that it hides
interface Named { val name: String }
interface Sized { val size: Int }
class A(override val name: String) : Named
class Box(override val name: String, override val size: Int) : Named, Sized

fun may(n: Int): Int? = if (n > 1) n else null

// the binding of a type switch has the name of the subject
fun bound(s: Any) {
    when (s) {
        is String -> { val s = s.length; println("length $s") }
        is Int -> for (s in 1..s) println("count $s")
        else -> println("other $s")
    }
}

fun value(s: Any): Any = when (s) {
    is String -> { val t = s; run { val s = t.length + s.length; println(s) }; s.uppercase() }
    is Int -> s + 1
    else -> s
}

fun branches(x: Int) {
    run { val x = if (x > 1) { println("then"); x + 1 } else x; println("if $x") }
    run { val x = when { x > 3 -> { println("big"); x * 2 }; x > 1 -> x; else -> 0 }; println("when $x") }
    run { val x = may(x) ?: x; println("elvis $x") }
    for (k in 1..2) { val x = may(x - 1) ?: continue; println("continue $x") }
    println(x)
}

fun lookups(m: Map<String, String>, k: String, d: String) {
    run { val k = m[k] ?: k; println("get $k") }
    run { val d = m.getOrDefault(k, d); println("default $d") }
    run { val m = m[k] ?: m.size.toString(); println("map $m") }
}

// the message of the exception is about the value that is cast
fun cast(o: Any) {
    try { val o = o as Sized; println("size ${o.size}") } catch (e: ClassCastException) { println("null: ${e.message?.contains("null cannot")}") }
    run { val o = o as? Named; println("name ${o?.name}") }
}

fun pairs(p: Pair<Int, Int>) {
    run { val (p, q) = p; println("$p $q") }
    listOf(p).forEach { (q, p) -> println("$q $p") }
}

inline fun <T, R> T.pipe(x: Int, f: (T) -> R): R { val r = f(this); for (x in 0 until x) print("."); println(); return r }

fun inlined(x: Int, r: Int) { println("x$x".pipe(x + 1) { it + x + r }); println(x.pipe(2) { x -> for (x in 1..x) print(x); x }) }

fun main() {
    bound("abc"); bound(2); bound(1.5); println(value("ab")); println(value(1)); branches(1); branches(4)
    lookups(mapOf("a" to "b"), "a", "z"); lookups(mapOf(), "q", "z"); cast(A("n")); cast(Box("m", 2)); cast("s"); pairs(1 to 2); inlined(1, 2)
}
