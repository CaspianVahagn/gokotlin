// P-428: the neighbours of a `vararg` that is not the last parameter (a Go slice parameter): an `inline` function, a function reference, an override through an
// interface and an open class, a local function, a secondary constructor that delegates with a spread, a `suspend` function (ctx first), a nullable generic element,
// named arguments out of order, and a vararg spread on into one that is not last.
interface Layout {
    fun place(vararg ids: Int, gap: Int): String
}

open class Base : Layout {
    override fun place(vararg ids: Int, gap: Int): String = "base" + ids.size + "/" + gap
}

class Derived : Base() {
    override fun place(vararg ids: Int, gap: Int): String = "derived" + ids.sum() + "/" + gap + ":" + super.place(*ids, gap = gap)
}

@Suppress("NOTHING_TO_INLINE")
inline fun inlined(vararg xs: String, sep: String = ","): String = xs.joinToString(sep)

inline fun inlinedLambda(vararg xs: Int, block: (Int) -> Int): Int {
    var t = 0
    for (x in xs) t += block(x)
    return t
}

fun ref(vararg xs: String, suffix: String): String = xs.joinToString("") + suffix

class Grid(vararg val cells: Int, val title: String) {
    constructor(title: String, n: Int) : this(*IntArray(n) { it + 1 }, title = title)

    fun show(): String = title + cells.contentToString()
}

fun <T> nullables(vararg xs: T?, mark: String): String = xs.joinToString(mark) { it?.toString() ?: "-" }

suspend fun later(vararg xs: Int, k: Int): Int = xs.sum() * k

fun trace(s: String): String {
    println("eval $s")
    return s
}

fun order(vararg xs: String, a: String, b: String): String = xs.joinToString("") + a + b

// an `inline` function whose vararg is spread on into a vararg that is not last
@Suppress("NOTHING_TO_INLINE")
inline fun passOn(vararg xs: String): String = ref(*xs, suffix = "!")

suspend fun main() {
    val layouts: List<Layout> = listOf(Base(), Derived())
    for (l in layouts) println(l.place(1, 2, 3, gap = 4))
    println(Derived().place(gap = 1))

    println(inlined("a", "b"))
    println(inlined(sep = "-"))
    val arr = arrayOf("x", "y")
    println(inlined(*arr, sep = "+"))
    println(inlinedLambda(1, 2, 3) { it * it })

    val f = ::ref
    println(f(arrayOf("r", "s"), "?"))

    fun local(vararg parts: Int, scale: Int): Int = parts.sum() * scale
    println(local(1, 2, scale = 3))
    println(local(scale = 3))

    println(Grid(7, 8, title = "g").show())
    println(Grid("h", 3).show())

    println(nullables<Int?>(1, null, 3, mark = "."))
    println(nullables<String?>(mark = "."))

    println(later(1, 2, k = 10))

    // named arguments in another order than declared: evaluated in source order
    println(order(b = trace("b"), xs = arrayOf(trace("x1"), trace("x2")), a = trace("a")))
    println(order(trace("e1"), b = trace("b"), a = trace("a")))

    println(passOn("p", "q"))
    println(passOn())
}
