package lib

// P-784: arrays under a wider element type in a library, read by package app through its header: a public `val` keeps the declared type, so its array is made with it; a private one is another name of the array
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

val squares: Array<Sq> = arrayOf(Sq(1), Sq(2))
val shapes: Array<out Shape> = arrayOf(Sq(3))
private val own: Array<out Shape> = squares

fun total(xs: Array<out Shape>): Int = xs.sumOf { it.area() }
fun ownTotal(): Int { var n = 0; for (x in own) n += x.area(); return n }
inline fun largest(xs: Array<out Shape>): Int = xs.maxOf { it.area() }
