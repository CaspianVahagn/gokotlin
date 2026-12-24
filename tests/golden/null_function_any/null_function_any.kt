// P-462: a null function value is null as an Any?, a type parameter value and an element of a List<Any?>.
class Holder(val cb: (() -> Unit)?)

private var calls = 0

private fun none(): (() -> Unit)? {
    calls++
    return null
}

private fun some(): (() -> Unit)? = { calls++ }

private fun isNull(a: Any?) = a == null

private fun <T> generic(t: T): String {
    val a: Any? = t
    return "${t == null} ${a == null} $t"
}

private fun <T> boxed(t: T): Any? = t

private fun count(vararg xs: Any?) = xs.count { it == null }

private fun returned(): Any? = none()

private fun <T> id(t: T) = t

private fun twice(i: Int) = i * 2

fun main() {
    val n: (() -> Unit)? = none()
    val f: (() -> Unit)? = some()

    val a: Any? = n
    val b: Any? = f
    println("${a == null} ${b == null}")
    println(isNull(n))
    println(isNull(f))
    println(isNull(returned()))

    var v: Any? = "x"
    v = n
    println(v == null)

    val list: List<Any?> = listOf(n, f)
    println("${list[0] == null} ${list[1] == null}")
    val mutable = mutableListOf<Any?>()
    mutable.add(n)
    mutable.add(f)
    println("${mutable[0] == null} ${mutable[1] == null}")
    val map = mapOf<String, Any?>("n" to n, "f" to f)
    println("${map["n"] == null} ${map["f"] == null}")
    val pair: Pair<Any?, Any?> = Pair(n, f)
    println("${pair.first == null} ${pair.second == null}")

    println(generic(n))
    println(boxed(n) == null)
    println(boxed(f) == null)

    val e: Any = n ?: "elvis"
    println(e)
    val g: Any? = n ?: none()
    println(g == null)
    val l: Any? = n?.let { it }
    println(l == null)
    val m: Any? = f?.let { it }
    println(m == null)

    println("$n")
    println("v=${n}")
    println(n)
    println(count(n, f, null, n))

    val h: Any? = Holder(null).cb
    println(h == null)
    val k: Any? = Holder(f).cb
    println(k == null)

    when (val w: Any? = n) {
        null -> println("null")
        else -> println("value $w".take(5))
    }
    println(a is Any)
    println(calls)

    val functions = listOf<(Int) -> Int>(::twice, ::id)
    println(functions.size)
    println(functions.contains(::id))
}
