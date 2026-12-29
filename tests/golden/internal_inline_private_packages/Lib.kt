package lib

import kotlinx.coroutines.delay

// P-826: the body of an `internal inline` function is copied to its callers, and it may use the private declarations of this file: a caller in another package goes through an exported accessor

private fun make(): Int = 5
internal inline fun v(f: () -> Unit) { println(make()); f() }

// a constant is its value, a property has a getter and a setter
private const val LIMIT = 7
private var counter = 0
internal inline fun count(f: (Int) -> Unit) { counter++; counter += 2; f(counter); counter = counter * 2; f(counter + LIMIT) }

private val names = mutableListOf("n")
private val table = IntArray(4)
internal inline fun lists(f: (Any) -> Unit) { names.add("x"); names += "y"; for (n in names) f(n); table[1] = table[1] + 3; table[2]++; for (t in table) f(t) }

private val lazyText by lazy { println("lazy init"); "lazy" }
private lateinit var late: String
private val String.twice: String get() = this + this
private var level: Int
    get() = counter * 10
    set(v) { counter = v / 10 }
var seen = 0
    private set
internal inline fun properties(f: (Any) -> Unit) { f("before"); f(lazyText); f(lazyText); late = "set"; f(late); f("z".twice); level = 50; level += 10; f(level); seen = 4; seen++ }

// overloads, a default that another package cannot see, a vararg
private fun greet(name: String, greeting: String = "hi$LIMIT", vararg rest: Int): String = "$greeting $name ${rest.toList()}"
private fun greet(n: Int): String = "int $n"
internal inline fun greets(f: (String) -> Unit) { f(greet("a")); f(greet("b", "yo")); f(greet("c", rest = intArrayOf(1, 2))); f(greet(3)) }

// type parameters, null, function values, `Nothing`, `suspend`
private fun <T> wrap(x: T): List<T> = listOf(x, x)
private fun <T : Comparable<T>> larger(a: T, b: T): T = if (a > b) a else b
internal inline fun <T : Comparable<T>> generics(a: T, b: T, f: (Any?) -> Unit) { f(wrap(a)); f(wrap<T?>(null)); f(larger(a, b)) }

private fun maybe(s: String?): Int? = s?.length
private fun apply2(f: (Int) -> Int): Int = f(make())
private var handler: ((String) -> Unit)? = null
private fun fail(): Nothing = throw IllegalStateException("failed")
internal inline fun values(f: (Any?) -> Unit) {
    f(maybe(null)); f(maybe("abc")); f(apply2 { it + 1 })
    handler = { println("handler $it") }
    handler?.invoke("x")
    try { fail() } catch (e: IllegalStateException) { f(e.message) }
}

private var ticks = 0
private suspend fun slow(n: Int): Int { delay(1); ticks++; return n * 2 }
internal suspend inline fun slowly(f: (Int) -> Unit) { f(slow(4)); f(slow(5)); f(ticks) }

// a private inline function brings in what it uses; the name of the accessor is taken
private inline fun guarded(f: () -> Unit) { if (make() == 5) f() }
internal inline fun guards(f: () -> Unit) = guarded { f() }
fun counterForInline(): String = "the program's own"

// in this package nothing changes
fun local() { v { println("local") } }
