open class A(val v: Int)

class B(v: Int) : A(v)

open class W<T>(val t: T)

class IW(n: Int) : W<Int>(n)

fun main() {
    val w: Any = IW(2)
    if (w is IW) println(w.t)

    val any: Any = B(1)
    if (any is B) println(any.v)
    println((any as A).v)
}
