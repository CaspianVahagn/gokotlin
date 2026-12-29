// P-514: from Kotlin 2.5 on this error comes from Kotlin's backends, not from its frontend; gokotlin runs the check itself
open class Counter {
    open tailrec fun down(n: Int): Int = if (n == 0) 0 else down(n - 1)
    tailrec fun fine(n: Int): Int = if (n == 0) 0 else fine(n - 1)
}

abstract class Base {
    protected open tailrec fun last(xs: List<Int>, i: Int): Int = if (i == xs.size - 1) xs[i] else last(xs, i + 1)
}

fun main() {
    println(Counter().down(3) + Counter().fine(3))
}
