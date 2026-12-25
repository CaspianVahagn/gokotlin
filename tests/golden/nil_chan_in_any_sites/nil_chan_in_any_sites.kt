// P-512: more places a null `Chan` or `Flow` goes to `Any?`: a property, a type argument, a lambda result, `if`, a list, `?.let`; the operand runs once.
import gokotlin.concurrent.*
import kotlinx.coroutines.flow.Flow

fun gate(): Chan<Int>? = null
fun flo(): Flow<Int>? = null
fun calls(): Chan<Int>? { println("called"); return null }
class Holder(var v: Any?)
class Gen<T>(val v: T) { fun none() = v == null }
fun <T> pick(c: Boolean, a: T, b: T): T = if (c) a else b
inline fun show(f: () -> Any?) = println(f() == null)
fun main() {
    val h = Holder(1)
    h.v = gate()
    println(h.v == null)
    h.v = flo()
    println(h.v == null)
    println(flo())
    println(flo() is Any)
    println(Gen(gate()).none())
    println(pick(true, gate(), null) == null)
    show { gate() }
    show { calls() }
    val i: Any? = if (h.v == null) gate() else 1
    println(i == null)
    println(listOf(gate()).contains(null))
    println(arrayOf<Any?>(gate(), flo())[0] == null)
    val any: Any? = calls()
    println(any)
    println(calls() is Any)
    println(calls() as Any?)
    var w: Any? = "x"
    w = w?.let { gate() }
    println(w == null)
    println(listOf<Any?>(gate()) == listOf<Any?>(null))
}
