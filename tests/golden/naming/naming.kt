// keywords, predeclared names, export case and the compiler temporaries as Kotlin names
private val type = 1
private val type_ = 10
private val range = 2
internal val select = 3

fun go(func: Int, map: Int): Int {
    val chan = func + map
    val interface_ = chan * 2
    val default = interface_ - 1
    return default
}

private fun defer(x: Int): Int = x + 1

fun lenOf(xs: IntArray): String {
    val len = 3
    val string = "s"
    val nil = 0
    val int = xs.size
    return "$len$string$nil$int"
}

fun temps(n: Int): Int {
    val _t1 = n + 1
    val `my name` = _t1 * 2
    val my_name = `my name` + 1
    val x = if (n > 0) _t1 else my_name
    return x + `my name`
}

private fun sum(xs: IntArray): Int {
    var total = 0
    var i = 0
    while (i < xs.size) {
        total += xs[i]
        i++
    }
    return total
}

fun shadow(xs: IntArray): Int {
    val sum = sum(xs)
    return sum + 1
}

fun foo() = 1
private fun Foo2() = 2
fun foo2() = 3

fun main() {
    println(type + type_ + range + select)
    println(go(1, 2))
    println(defer(1))
    println(lenOf(intArrayOf(1, 2)))
    println(temps(2))
    println(shadow(intArrayOf(1, 2, 3)))
    println(foo() + Foo2() + foo2())
}
