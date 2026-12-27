// P-705: enum entries with a `toString` of their own: it is the text of the entry, `name` stays the name, and it runs in Kotlin's order
var calls = 0

enum class E {
    A { override fun toString(): String = "a!" },
    B,
}

enum class All {
    X { override fun toString() = "ex" },
    Y { override fun toString() = super.toString().lowercase() },
    Z { override fun toString() = "$name/$ordinal/" + super.toString() },
}

enum class Own {
    P { override fun toString() = "p!" },
    Q;

    override fun toString() = "own " + name
}

enum class Both {
    UP {
        override val sign = 1
        override fun apply(x: Int) = x + 1
        override fun hint() = "up"
        override fun toString() = "^${hint()} ${apply(1)}"
    },
    DOWN {
        override val sign = -1
        override fun apply(x: Int) = x - 1
    },
    ;

    abstract val sign: Int
    abstract fun apply(x: Int): Int
    open fun hint() = "-"
}

enum class Fx {
    LOUD {
        var n = 0
        override fun toString(): String {
            calls++
            n++
            return "loud$n"
        }
    },
    QUIET,
}

enum class Ctor(val code: Int) {
    ONE(1) { override fun toString() = "one=$code" },
    TWO(2),
}

interface Named { fun title(): String }

enum class Impl : Named {
    I { override fun toString() = "i of ${title()}" },
    J;

    override fun title() = name.lowercase()
}

fun any(a: Any) = println(a)

fun pick(e: E) = when (e) {
    E.A -> "first $e"
    E.B -> "second $e"
}

fun main() {
    println(E.A)
    println(E.B)
    println("${E.A} ${E.B} ${E.entries}")
    println(E.entries)
    println(E.values().toList())
    println(listOf(E.A, E.B))
    println(E.A.name + E.B.name)
    println(E.A.toString().length)
    any(E.A)
    val a: Any = E.A
    println("$a $a".uppercase())
    println(a.toString())
    println(mapOf(E.A to 1, E.B to 2))
    println(mutableMapOf(E.A to E.A)[E.A])
    println(E.valueOf("A"))
    println(E.valueOf("A").name)
    println(E.entries.map { it.toString() + ":" + it.name })
    println(E.entries.joinToString())
    println(E.entries.sorted())
    println(setOf(E.A))
    println(E.A to E.B)
    for (e in E.entries) println(pick(e))
    var n: E? = null
    println("$n")
    n = E.A
    println("$n " + n)
    println(n?.toString())
    println(All.entries)
    println("${All.X} ${All.Y} ${All.Z}")
    println(All.entries.map { it.name })
    println(Own.entries)
    println(Own.P.name + Own.Q.name)
    println("${Both.UP} ${Both.DOWN} ${Both.UP.apply(1)} ${Both.DOWN.hint()} ${Both.UP.sign}")
    println(Both.entries.joinToString { "$it" })
    println("${Fx.LOUD} ${if (calls > 0) calls else -1}")
    val f = Fx.LOUD
    println("$f $calls ${Fx.QUIET} $f $calls")
    val anyF: Any = f
    println("$anyF $calls " + f + " " + calls)
    println(listOf(f).toString() + calls)
    println("${Ctor.ONE} ${Ctor.TWO} ${Ctor.ONE.code}")
    println("${Impl.I} ${Impl.J} ${(Impl.I as Named).title()}")
    val named: Named = Impl.I
    println(named)
    order()
}

var state = "s0"

enum class W {
    A {
        override fun toString(): String {
            calls++
            return "A$calls"
        }
    },
    B,
}

enum class R {
    A { override fun toString() = "r:$state" },
    B,
}

fun touch(): Int {
    state += "!"
    return state.length
}

fun bump(): Int {
    calls += 10
    return calls
}

fun order() {
    calls = 0
    var n = 1
    val w = W.A
    println("$w ${if (n > 0) calls else 2}")
    println("$w ${bump()} $w ${bump()}")
    println(w.toString() + bump() + w.toString() + calls)
    println(w.toString() + "," + calls + "," + bump())
    println(W.A.toString() + "," + calls)
    val ws = listOf(w, W.B)
    println("$ws ${bump()} $ws")
    val any: Any = w
    println("$any ${bump()} $any")
    println("$w $w $calls")
    val r = R.A
    println("$r ${touch()} $r")
    println(r.toString() + touch() + r)
    val rs = listOf(r)
    println("$rs ${touch()} $rs")
    val x: W? = w
    println("$x ${bump()} $x")
}
