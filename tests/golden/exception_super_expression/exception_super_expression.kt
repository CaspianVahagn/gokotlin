// P-317 (RW-04): the arguments of the supertype call may be any expression: they are evaluated before the superclass's constructor and the
// property initialisers, as on the JVM
class ApiException(val status: Int, val errors: List<String>) : Exception(errors.joinToString("; "))

class Templated(code: Int, where: String?) : RuntimeException("code $code at ${where ?: "?"}")

class Wrapped(val inner: Throwable?) : IllegalStateException("wrapped: ${inner?.message}", inner ?: IllegalArgumentException("none"))

class ByCause(e: Exception) : Exception(e.cause ?: e)

class Branchy(n: Int) : Exception(if (n > 0) "positive" else when (n) { 0 -> "zero"; else -> "negative" })

fun trace(s: String): String {
    println("eval $s")
    return s
}

open class AppEx(msg: String) : Exception(msg) {
    init { println("AppEx init: $msg") }
}

class Leaf(x: Int) : AppEx(trace("leaf $x")) {
    val y = trace("Leaf.y")
}

open class Mid(parts: List<String>) : AppEx(parts.joinToString("+")) {
    val count = parts.size
}

class Bottom(parts: List<String>) : Mid(parts.map { it.uppercase() })

class Secondary(val text: String) {
    constructor(xs: List<Int>) : this(xs.joinToString(",") { "#$it" })
}

class SecondaryEx(msg: String) : Exception(msg) {
    constructor(code: Int, xs: List<String>) : this("$code: " + xs.joinToString())
}

fun risky(s: String): String = if (s.isEmpty()) throw IllegalArgumentException("empty") else s

// a `try` and a builder lambda in the argument
class Guarded(s: String) : Exception(try { risky(s) } catch (e: IllegalArgumentException) { "guarded: ${e.message}" })

class Built(n: Int) : Exception(buildString { repeat(n) { append(it) } })

fun main() {
    try {
        throw ApiException(422, listOf("name is empty", "age < 0"))
    } catch (e: ApiException) {
        println(e.status)
        println(e.message)
        println(e.errors.size)
    }
    try {
        throw ApiException(500, emptyList())
    } catch (e: Exception) {
        println("[${e.message}]")
        println(e is ApiException)
    }
    println(Templated(7, null).message)
    println(Templated(8, "main").message)
    val w = Wrapped(null)
    println(w.message)
    println(w.cause?.message)
    println(Wrapped(IllegalStateException("boom")).cause?.message)
    println(ByCause(Exception("top", Exception("root"))).message)
    println(ByCause(Exception("alone")).cause?.message)
    println("${Branchy(3).message} ${Branchy(0).message} ${Branchy(-1).message}")
    val leaf = Leaf(4)
    println("${leaf.message} ${leaf.y}")
    try {
        throw Leaf(5)
    } catch (e: AppEx) {
        println("caught AppEx: ${e.message}")
    }
    val b = Bottom(listOf("a", "b"))
    println("${b.message} ${b.count}")
    println(Secondary(listOf(1, 2, 3)).text)
    println(SecondaryEx(404, listOf("x", "y")).message)
    println(Guarded("ok").message)
    println(Guarded("").message)
    println(Built(3).message)
}
