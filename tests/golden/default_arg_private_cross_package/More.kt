package lib

// a second file of lib: its call of greet is one of the same package and keeps the copied default

private val limit = 10
private fun <T> nothingYet(): List<T> = listOf()

fun fromMore() = greet("more")

// generic: the default reads the receiver of a generic class, a parameter of a generic function, or names T only in its result
class Box<T>(val items: List<T>) {
    private val count = 1
    fun take(n: Int = count): List<T> = items.take(n)
}

class Pool<T>(private val seed: T) {
    fun get(v: T = seed): T = v
}

fun <T> pick(xs: List<T>, at: Int = lastIndexOf(xs)): T = xs[at]
private fun <T> lastIndexOf(xs: List<T>) = xs.size - 1

fun <T> emptyOr(xs: List<T> = nothingYet()): Int = xs.size

// the class's type argument from a constructor call and from a subclass's delegating call
open class Holder<T>(val v: T, val list: List<T> = nothingYet()) {
    fun size() = list.size
}

// the copy's default of a private property of a data class
data class Point(val x: Int, private val y: Int) {
    fun sum() = x + y
}

// a default that needs statements in Go
fun choose(n: Int, s: String = if (n > limit) "big" else "small") = s

// an anonymous object is a class of lib that Go does not export
interface Greeter { fun hi(): String }

fun handler(h: Greeter = object : Greeter { override fun hi() = "anon " + limit }) = h.hi()
