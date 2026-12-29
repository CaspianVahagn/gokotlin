// P-819: every place with an expression is checked: an initializer, a getter, a default value, an argument of a constructor, a lambda, a branch, a class inside of a class
interface A {
    fun a(): Int
}

open class Holder(val x: Any)

val top = object : A { }
val topLazy by lazy { object : A { } }
val topGetter: Any get() = object : A { }

fun expressionBody() = object : A { }
fun default(x: Any = object : A { }) = x
inline fun inlined(f: () -> Unit): Any { f(); return object : A { } }

class C(p: Any = object : A { }) : Holder(object : A { }) {
    val member = object : A { }
    var set: Int = 1
        set(value) {
            println(object : A { })
            field = value
        }

    init {
        println(object : A { })
    }

    constructor(i: Int, j: Int) : this(object : A { }) {
        println(object : A { })
    }

    fun method() {
        fun local() = println(object : A { })
        local()
    }

    companion object {
        val all = listOf(1, 2).map { object : A { } }
    }
}

enum class E(val x: Any) {
    X(object : A { }) {
        override fun m() = println(object : A { })
    };

    abstract fun m()
}

fun flow(n: Int) {
    val a = if (n > 1) object : A { } else null
    when (n) {
        1 -> println(object : A { })
        else -> try {
            println(object : A { })
        } catch (e: Exception) {
            println(object : A { })
        }
    }
    for (i in 0..n) {
        class L : A
        println(L())
    }
    val nested = object : A {
        override fun a(): Int {
            val inner = object : A { }
            return inner.a()
        }
    }
    val function = fun(): A { return object : A { } }
    println("$a $nested $function ${object : A { }}")
}

fun main() = flow(1)
