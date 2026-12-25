// P-585: defaults of a library that read a `T?` field or parameter, taken by calls that have the type argument; the private fields are read by helpers (P-230)
package lib

data class Q<T>(val a: T?, var b: T?, val s: String = "$b", val e: Boolean = b == null)
data class Hid<T>(private val a: T?, val b: T?, val n: Int = 0) { fun text(): String = "$a $b $n" }
open class Src<T>(val v: T?, private val d: T) {
    fun own(x: T? = v, y: T = v ?: d, l: List<Any?> = listOf<Any?>(v, d)): String = "$x $y $l"
}
fun <T> fn(x: T?, y: T? = x, z: Boolean = y == null, q: Q<T> = Q(x, y)): String = "$x $y $z $q"
fun <T> Src<T>.ext(x: T? = v, t: String = "<$v>"): String = "$x $t"
