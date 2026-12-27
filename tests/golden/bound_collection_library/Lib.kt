// P-775: type parameters bounded by a collection in the API of a library: its header names the ones that the bodies cast to the bound
package lib

interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

fun <T : List<Shape>> areas(x: T): Int = x.sumOf { it.area() }
fun <E, C : Collection<E>> C.logged(): C { println(size); return this }
fun <T : List<Shape>> keep(x: T): T = x
class Box<C : List<Int>>(val items: C) { fun total() = items.sum() }
val <T : List<Int>> T.half: Int get() = size / 2
