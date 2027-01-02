// @GoOverloads on a declaration that cannot have variants is an error, one that has nothing to do is a warning (P-38)

import gokotlin.GoOverloads

interface Source {
    @GoOverloads
    fun read(n: Int = 1): Int
}

open class Base {
    @GoOverloads
    open fun load(n: Int = 1): Int = n
}

open class Shape(val x: Int) {
    @GoOverloads
    constructor(x: Int, scale: Int) : this(x * scale)
}

class Pair2<T>(val a: T) {
    @GoOverloads
    constructor(a: T, b: Int = 1) : this(a)
}

enum class Level(val n: Int) {
    Low(1);

    @GoOverloads
    constructor(a: Int, b: Int = 1) : this(a + b)
}

@GoOverloads
private fun hidden(n: Int = 1): Int = n

@GoOverloads
internal fun shared(n: Int = 1): Int = n

@GoOverloads
fun plain(n: Int): Int = n

@GoOverloads
fun <T> first(xs: List<T>, skip: Int = 0): T = xs[skip]

@GoOverloads
suspend fun fetch(n: Int = 1): Int = n

class Started {
    companion object {
        init {
            println("start")
        }

        // P-887
        @GoOverloads
        fun take(n: Int, m: Int = plain(1)): Int = n + m
    }
}

fun main() {
    println(hidden() + shared() + plain(1))
}
