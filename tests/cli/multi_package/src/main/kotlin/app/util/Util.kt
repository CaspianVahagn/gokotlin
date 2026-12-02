package app.util

const val MAX_ITEMS = 3

var visits = 1

fun greet(name: String): String = "util says hello to " + name

fun String.shout(): String = uppercase() + "!"

// internal: visible in the whole module, so exported when there are several packages
internal fun secret(n: Int): Int = n * 2

fun usesSecret(): Int = secret(21)

class Box<T>(val value: T) {
    fun <R> map(f: (T) -> R): Box<R> = Box(f(value))
}

object Counter {
    var count = 0
    fun inc() { count++ }
}

enum class Color(val hex: String) { RED("#f00"), GREEN("#0f0"), BLUE("#00f") }
