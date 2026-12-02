// Q51: `f(*arr)` passes a copy: a callee that writes to its vararg parameter does not change the caller's array.
fun zeroFirst(vararg xs: Int): Int {
    xs[0] = 0
    return xs.size
}

fun sum(vararg xs: Int): Int {
    var total = 0
    for (x in xs) total += x
    return total
}

fun first(vararg xs: Int): Int = xs[0]

fun passOn(vararg xs: Int): Int = zeroFirst(*xs)

fun main() {
    val arr = intArrayOf(5, 6, 7)
    println(zeroFirst(*arr))
    println(arr.contentToString())
    println(sum(*arr))
    println(first(*arr))
    println(passOn(*arr))
    println(arr.contentToString())
}
