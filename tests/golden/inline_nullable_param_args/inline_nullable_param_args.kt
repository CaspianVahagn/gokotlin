// P-448 (NG-010): a nullable parameter of an inline function that is given a value of a type without null: the default `DEFAULT`, a `val`, a call. The null checks and the
// `when` over it are decided, the argument is evaluated once.
val DEFAULT = "a"
const val CD = "c"
val ND: String? = null
val NUM = 3

enum class Color { RED, BLUE }

@JvmInline
value class Id(val n: Int)

class P(val n: Int) {
    fun hi(): String = "hi$n"
}

val SH = P(8)

inline fun f(s: String? = DEFAULT, block: () -> Unit) {
    if (s != null) println(s)
    block()
}

inline fun viaConst(s: String? = CD, block: () -> Unit) {
    if (s != null) println(s)
    block()
}

inline fun viaNull(s: String? = ND, block: () -> Unit) {
    if (s != null) println(s) else println("null")
    block()
}

inline fun num(n: Int? = NUM, block: (Int) -> Unit) {
    if (n != null) block(n + 1)
    if (null == n) println("no")
    val m = n ?: 0
    println(m)
    println(n)
}

inline fun obj(p: P? = SH, block: () -> Unit) {
    if (p != null) println(p.n)
    println(p?.hi())
    block()
}

inline fun many(c: Color? = Color.RED, i: Id? = Id(3), b: Boolean? = true, block: () -> Unit) {
    if (c != null) println(c)
    if (i != null) println(i.n)
    if (b == null) println("no b") else println(b)
    println(when (c) {
        null -> "null"
        Color.RED -> "r"
        Color.BLUE -> "b"
    })
    block()
}

inline fun whens(n: Int?, s: String?, block: () -> Unit) {
    println(when (n) {
        1 -> "one"
        2 -> "two"
        else -> "other"
    })
    println(when (s) {
        "a" -> 1
        "b" -> 2
        null -> 3
        else -> 4
    })
    if (n == s?.length) println("eq")
    println(s?.let { it + "!" } ?: "none")
    block()
}

fun text(): String {
    println("text")
    return "made"
}

fun two(): Int = 2

fun main() {
    f { println("f") }
    f("x") { println("f") }
    f(null) { println("f") }
    val local = "local"
    f(local) { println("f") }
    val nullable: String? = "nullable"
    f(nullable) { println("f") }
    f(text()) { println("f") }
    viaConst { println("c") }
    viaNull { println("n") }
    num { println(it) }
    num(null) { println(it) }
    num(two()) { println(it) }
    obj { println("o") }
    many { println("m") }
    val c = Color.BLUE
    val i = Id(4)
    many(c, i) { println("m") }
    many(null, null, null) { println("m") }
    val n = two()
    val s = "b"
    whens(n, s) { println("w") }
    whens(two(), text()) { println("w") }
    whens(null, null) { println("w") }
    if (text() != null) println("never null")
}
