package shapes

// P-40 (ADR-0030 section 4): the shapes a Go consumer sees for classes, data classes, enums, objects, interfaces, sealed hierarchies,
// generics, nullables and collections. The Go test in ../../../../types_test.go has one assertion per row of the table in docs/dialect.md.

// ---- classes and constructors
class Point(val x: Int, var y: Int) {
    fun sum(): Int = x + y
    fun moveBy(d: Int) { y += d }
}

class Temperature(var celsius: Int) {
    val fahrenheit: Int get() = celsius * 9 / 5 + 32
}

class Meter private constructor(val value: Int) {
    companion object {
        fun create(v: Int): Meter = Meter(v)
    }
}

class Box<T>(var item: T) {
    fun <R> map(f: (T) -> R): Box<R> = Box(f(item))
    fun get(): T = item
}

fun <T> firstOr(xs: List<T>, d: T): T = if (xs.isEmpty()) d else xs[0]

fun String.shout(): String = uppercase() + "!"

// ---- data class
data class Num(val v: Int, val label: String)

// ---- enum, object
enum class Color(val rgb: Int) {
    Red(1), Green(2), Blue(3);
    fun next(): Color = Color.entries[(ordinal + 1) % Color.entries.size]
}

object Registry {
    var hits = 0
    fun hello(): String { hits++; return "hello #$hits" }
}

// ---- interfaces: open to Go, closed (sealed), fun interface
interface Named {
    val name: String
    fun greet(): String = "Hello, $name"
}

fun describe(n: Named): String = n.greet() + " / " + n.name

// P-354: `is Named` is nominal: a Go type is a Named when it declares the marker IsNamed_(), not because it has Name() and Greet()
fun isNamed(x: Any): Boolean = x is Named

fun interface Handler {
    fun handle(x: Int): Int
}

fun runHandler(h: Handler, x: Int): Int = h.handle(x)

sealed interface Expr
class Lit(val n: Int) : Expr
class Add(val l: Expr, val r: Expr) : Expr

fun eval(e: Expr): Int = when (e) {
    is Lit -> e.n
    is Add -> eval(e.l) + eval(e.r)
}

fun literal(n: Int): Expr = Lit(n)

// ---- open class
open class Animal(val name: String) {
    open fun sound(): String = "..."
    fun describe(): String = "$name says ${sound()}"
}

class Dog(name: String) : Animal(name) {
    override fun sound(): String = "woof"
}

// ---- collections and nullables
fun total(xs: MutableList<Int>): Int {
    xs.add(100)
    return xs.sum()
}

fun newList(): MutableList<Int> = mutableListOf(1, 2, 3)

fun squares(n: Int): List<Int> {
    val out = ArrayList<Int>()
    for (i in 1..n) out.add(i * i)
    return out
}

fun countWords(words: List<String>): Map<String, Int> {
    val m = HashMap<String, Int>()
    for (w in words) m[w] = (m[w] ?: 0) + 1
    return m
}

fun distinctOf(xs: List<Int>): Set<Int> = xs.toSet()

fun lengthOrNull(s: String?): Int? = if (s == null) null else s.length

fun orMinusOne(n: Int?): Int = n ?: -1

fun sizeOrNeg(xs: List<Int>?): Int = if (xs == null) -1 else xs.size

fun maybeList(n: Int): List<Int>? = if (n < 0) null else listOf(n)

fun pairOf(a: Int, b: String): Pair<Int, String> = Pair(a, b)

fun swap(p: Pair<Int, String>): Pair<String, Int> = Pair(p.second, p.first)

fun attempt(n: Int): Result<Int> = if (n < 0) Result.failure(IllegalArgumentException("negative")) else Result.success(n * 2)

// ---- exceptions
class AppError(message: String, val code: Int) : Exception(message)

fun fail(code: Int): Int = throw AppError("failed with $code", code)
