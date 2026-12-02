interface Mapper {
    fun <R> apply(x: R): R
}

abstract class Base {
    abstract fun <R> pick(x: R): R
}

class Fixed(val n: Int)

fun <T : Fixed> bound(t: T): T = t

class Box<T>(val v: T) {
    fun get(): T = v
}

class Opt<T>(val v: T?)

open class Holder<T>(val v: T) {
    fun <R> convert(x: R): R = x
}

open class Lifted {
    fun <R> plain(x: R): R = x
}

fun <R> unit(f: () -> R): R = f()

fun <K> keys(m: Map<K, Int>): Int = m.size

fun peek(b: Box<*>): Any? = b.get()

fun test(b: Any): Boolean = b is Box<*>

fun main() {
    fun <T> local(x: T): T = x
    println(local(1))
    val o = Opt<Int>(1)
    println(o.v)
    println(unit { println("x") })
}
