import go.math.big.*

fun main() {
    // P-19 (Q158): a pointer parameter of a Go function or method is nullable: `Exp(x, y, m *Int)` takes `nil` for "no modulus", a non-null argument needs no check
    val x = newInt(3L)!!
    val y = newInt(4L)!!
    println(Int().exp(x, y, null)!!.string())
    println(Int().exp(x, y, newInt(5L))!!.string())
}
