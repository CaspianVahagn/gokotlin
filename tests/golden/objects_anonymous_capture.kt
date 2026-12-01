interface Counter {
    fun next(): Int
}

open class Base(val start: Int) {
    open fun describe(): String = "base $start"
}

class Owner(val name: String) {
    var calls = 0

    fun greeter(): Counter = object : Counter {
        override fun next(): Int {
            calls++
            return calls + name.length
        }
    }
}

fun sharedVar(): Int {
    var n = 1
    val o = object : Counter {
        override fun next(): Int {
            n += 10
            return n
        }
    }
    n = 2
    val first = o.next()
    n++
    return first * 100 + o.next() + n
}

fun localFunction(k: Int): Int {
    fun twice(x: Int) = x * 2 + k
    val o = object {
        fun run(x: Int) = twice(x) + 1
    }
    return o.run(5)
}

fun superclass(extra: Int): String {
    var tag = "a"
    val o = object : Base(7) {
        override fun describe(): String = "obj " + start + " " + extra + " " + tag
        fun shout() = describe() + "!"
    }
    tag = "b"
    return o.shout()
}

fun main() {
    println(sharedVar())
    println(localFunction(3))
    println(superclass(9))
    val owner = Owner("abc")
    val g = owner.greeter()
    println(g.next())
    println(g.next())
    println(owner.calls)
    val b: Base = object : Base(1) {}
    println(b.describe())
}
