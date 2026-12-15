interface Api {
    fun get(): Int
}

// P-240 (GK-069): a local class is one error, at its declaration; its constructor calls, members, type and casts are not reported as well
// P-317: a local class is lifted to the file unless it captures something of its function; the error says what and how to fix it
fun denied(k: Int): Int {
    class Denied(val v: Int) : Api {
        override fun get() = v + k
    }
    val d = Denied(3)
    val apis: List<Api> = listOf(d)
    val other: Any = d
    return d.v + apis[0].get() + (if (other is Denied) other.get() else 0)
}

fun counts(): Int {
    var n = 0
    class Bump {
        fun bump() { n++ }
    }
    Bump().bump()
    return n
}

class Outer(val base: Int) {
    fun make(): Int {
        class Uses { fun twice() = base * 2 }
        return Uses().twice()
    }
}

fun <T : Any> boxed(x: T): String {
    class Holder(val v: T)
    return Holder(x).v.toString()
}

fun String.shout(): String {
    class Loud { fun say() = uppercase() }
    return Loud().say()
}

fun helpers(): Int {
    fun one() = 1
    class UsesHelper { fun get() = one() }
    return UsesHelper().get()
}

fun inherits(k: Int): Int {
    open class Base { val v = k }
    class Sub : Base()
    return Sub().v
}

fun main() {
    println(denied(1) + counts() + Outer(1).make() + boxed(2).length + "a".shout().length + helpers() + inherits(3))
}
