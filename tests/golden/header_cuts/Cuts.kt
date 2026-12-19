@file:Suppress("UNUSED_VARIABLE")

package lib

// P-198b: what the cut must get right beyond the Q1 table: chains of private declarations, private constructors and type aliases reached from defaults,
// expression bodies of Unit, `where` clauses, delegates, accessors with a visibility, extension properties, annotations that name a private constant

private const val NOTE = "old"

// a private inline function reached from a default keeps its body, and what that body names
fun tagged(s: String, tag: String = wrap(s)) = tag
@Suppress("NOTHING_TO_INLINE")
private inline fun wrap(s: String): String = "<" + s + close()
private fun close() = ">"

// a private constructor and a private type alias, reached from a default through a constructor call
class Token private constructor(val v: String) {
    constructor(n: Int) : this("#$n")
    companion object {
        fun of(s: String, t: Token = Token("$s.")) = t
    }
}
private typealias Pt = Pair2
class Pair2(val a: Int, val b: Int)
fun origin(p: Pair2 = Pt(0, 0)) = p.a + p.b

// Unit expression body, a where clause, a vararg
fun log(s: String) = println("log $s")
fun <T> largest(xs: List<T>): T where T : Comparable<T> = xs.maxOrNull()!!
fun count(vararg xs: Int) = xs.size

// a delegate, a private setter with a body, an extension property, a getter with its own type
val lazyName by lazy { "lazy" }
var level = 1
    private set(value) {
        field = value * 2
    }
fun raise() {
    level = level + 1
}
val String.twice get() = this + this
val answer: Int
    get(): Int = 42

@Deprecated(NOTE)
fun old() = 1
