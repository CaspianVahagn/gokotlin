// P-480 (Q1182, Q571): a member whose Go type is not the one of the member it stands for is a diagnostic (Go has no covariance), for properties as for functions.
open class Base(open val p: Any?)
class NarrowProperty(override val p: String?) : Base(p)

interface HasP { val p: Any? }
class NarrowGetter : HasP { override val p: String get() = "x" }
interface NarrowInterface : HasP { override val p: String? }
enum class NarrowEnum(override val p: String) : HasP { A("x") }

interface HasF { fun f(): Any? }
interface NarrowFunction : HasF { override fun f(): String? }
abstract class NarrowAbstract : HasF { abstract override fun f(): String? }
open class HasString { fun f(): String? = "a" }
class TwoSupertypes : HasString(), HasF

interface Source<T> { fun next(): T?; val last: T? }
class IntSource(override val last: Int?) : Source<Int> { override fun next(): Int? = last }
class Delegated(val s: Source<Int>) : Source<Int> by s

interface Named { fun name(): String }
fun <T : Named?> namedArg(t: T): String = t?.name() ?: "none"
fun <U : Named> optArg(u: U?) = namedArg(u)

fun <T> one(a: T, b: T) = a == b

fun main() {
    val a: MutableList<Int> = mutableListOf(1)
    val b: MutableList<Int?> = mutableListOf(1)
    println(one(a, b))
    val m: Map<String, Int> = mapOf("a" to 1)
    val n: Map<String, Any>? = mapOf("a" to 1)
    println(one(m, n))
    println(optArg(null as Named?))
}
