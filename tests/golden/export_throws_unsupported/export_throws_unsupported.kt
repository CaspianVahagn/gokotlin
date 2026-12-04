// @Throws on a declaration that cannot have the (T, error) wrapper is an error (P-39)

interface Source {
    @Throws(Exception::class)
    fun read(): Int
}

open class Base {
    @Throws(Exception::class)
    open fun load(): Int = 1

    @Throws(Exception::class)
    fun fixed(): Int = 2
}

class Derived : Base() {
    @Throws(Exception::class)
    override fun load(): Int = 3
}

abstract class Shape {
    @Throws(Exception::class)
    abstract fun area(): Int
}

object Registry {
    @Throws(Exception::class)
    fun find(): Int = 1
}

class Box<T>(val item: T) {
    @Throws(Exception::class)
    fun get(): T = item
}

class Util {
    companion object {
        @Throws(Exception::class)
        fun make(): Int = 1
    }
}

@Throws(Exception::class)
suspend fun <T> fetchFirst(xs: List<T>): T = xs[0]

@Throws(Exception::class)
private fun secret(): Int = 1

@Throws(Exception::class)
internal fun shared(): Int = 2

@Throws(Exception::class)
fun <T> first(xs: List<T>): T = xs[0]

@Throws(Exception::class)
inline fun twice(f: () -> Int): Int = f() + f()

fun main() {
    println(secret() + shared())
}
