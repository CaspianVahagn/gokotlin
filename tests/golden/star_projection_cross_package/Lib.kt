package lib

// P-391 (Q913): generic classes of their own package, star-projected here and in package app (their erased interface `BoxAny` is `lib.BoxAny` there)
class Box<T>(val v: T, val label: String) {
    fun get(): T = v

    fun describe(): String = "box " + label
}

open class Shelf<T>(val item: T, val name: String) {
    open fun title(): String = "shelf " + name

    fun fetch(): T = item
}

abstract class Mark<T>(val tag: T) {
    abstract fun mark(): String
}

// a star projection inside the class's own package: the plain `BoxAny`
fun peek(b: Box<*>): Any? = b.get()

class Outer {
    class Pair<A, B>(val first: A, val second: B) {
        fun show(): String = "(" + first + ", " + second + ")"
    }
}

sealed class Res<T> {
    abstract fun text(): String
}

class Ok<T>(val value: T) : Res<T>() {
    override fun text(): String = "ok " + value
}

class Err(val why: String) : Res<Nothing>() {
    override fun text(): String = "err " + why
}
