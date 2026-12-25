// P-521: a reading `vararg` function does not see a write to the spread array that happens while it runs; no copy where nothing can write
val glob = intArrayOf(1, 2)
fun read(vararg xs: Int): Int { glob[0] = 42; return xs[0] }

class Box {
    val items = arrayOf("a", "b")
    fun change() { items[0] = "changed" }
    fun first(vararg xs: String): String { change(); return xs[0] }
    fun run() = first(*items)
}

fun callback(f: () -> Unit, vararg xs: Int): Int { f(); return xs[0] }

fun forward(vararg xs: Int): Int = read(*xs)

interface Step { fun go() }
class Writes(val a: LongArray) : Step { override fun go() { a[0] = 9L } }
fun stepped(step: Step, vararg xs: Long): Long { step.go(); return xs[0] }

class Noisy(val a: CharArray) {
    override fun toString(): String { a[0] = 'z'; return "noisy" }
}
fun printed(value: Any, vararg xs: Char): String = "$value ${xs[0]}"

// nothing that can write: the array itself
fun sum(vararg xs: Int): Int { var s = 0; for (x in xs) s += x; return s }
fun logLine(tag: String, vararg fields: String) { println("$tag ${fields.joinToString(" ")} (${fields.size})") }

fun main() {
    println(read(*glob))
    println(glob[0])
    println(Box().run())
    val mine = intArrayOf(5, 6)
    println(callback({ mine[0] = 50 }, *mine))
    println(mine[0])
    glob[0] = 1
    println(forward(*glob))
    val longs = longArrayOf(3L)
    println(stepped(Writes(longs), *longs))
    val chars = charArrayOf('a')
    println(printed(Noisy(chars), *chars))
    println(sum(*glob))
    val fields = arrayOf("x", "y")
    logLine("AUDIT", *fields)
    // a new array that nothing else has, and a function's own `vararg` that it only reads: no copy
    val own = IntArray(2)
    own[0] = 8
    println(stepped2(Writes(longs), *own))
    println(passOn(1, 2))
    lazyCode()
}

fun stepped2(step: Step, vararg xs: Int): Int { step.go(); return xs[0] }
fun passOn(vararg xs: Int): Int = sum(*xs)

// a parameter whose `iterator()` or `next()` is code of the program writes the array while the callee reads it: a copy
val ints = intArrayOf(1, 2, 3)
fun reset() { ints[0] = 1; ints[1] = 2; ints[2] = 3 }
class Once(val k: Int) : Iterator<Int> { var n = 0; override fun hasNext() = n < 1; override fun next(): Int { n++; ints[k] = 88; return 7 } }
class Src : Iterable<Int> { override fun iterator(): Iterator<Int> { ints[0] = 5; return Once(1) } }
fun a1(s: Iterable<Int>, vararg xs: Int): String { var t = 0; for (i in s) t += i; return "$t${xs.toList()}" }
fun a2(s: Iterator<Int>, vararg xs: Int): String { var t = 0; while (s.hasNext()) t += s.next(); return "$t${xs.toList()}" }
fun a5(s: Pair<Int, Iterable<Int>>, vararg xs: Int): String { var t = 0; for (i in s.second) t += i; return "$t${xs.toList()}" }
fun a7(s: List<Iterable<Int>>, vararg xs: Int): String { var t = 0; for (l in s) for (i in l) t += i; return "$t${xs.toList()}" }
// loops over a list and a range run no code of the program: no copy
fun plain(s: List<Int>, vararg xs: Int): Int { var t = 0; for (i in s) t += i; for (i in 0 until 2) t += xs[i]; return t }
fun lazyCode() {
    println(a1(Src(), *ints)); reset()
    println(a2(Once(2), *ints)); reset()
    println(a5(1 to Src(), *ints)); reset()
    println(a7(listOf(Src()), *ints)); reset()
    println(plain(listOf(1), *ints))
}
