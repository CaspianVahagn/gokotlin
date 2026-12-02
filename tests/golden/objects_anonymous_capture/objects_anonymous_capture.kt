interface Counter {
    fun next(): Int
}

interface Named {
    fun label(): String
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

// `this` of an open class (S3-29): the object reads the field through the struct and the virtual member through the interface (`self`)
open class Shape(val name: String) {
    open fun tag(): String = "shape"

    fun named(): Named = object : Named {
        override fun label() = name + "/" + tag()
    }
}

class Square : Shape("square") {
    override fun tag(): String = "square"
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
    println(Shape("circle").named().label())
    println(Square().named().label())
}
