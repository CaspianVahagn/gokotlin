import kotlinx.coroutines.runBlocking

// A generic suspend function is a Go function with the context first (ADR-0029). Go infers its type
// arguments from the arguments after the `ctx` (P-396, Q950): an untyped constant of a type Go does not
// default to (`f<Long>(3)`) keeps them, an argument Go types as Kotlin does (`f(3)`, `f(n)`) drops them.

fun kind(v: Any?): String = when (v) {
    is Long -> "Long"
    is Int -> "Int"
    is Float -> "Float"
    is Double -> "Double"
    is UInt -> "UInt"
    is String -> "String"
    else -> "other"
}

suspend fun <T> f(v: T): String = "$v ${kind(v)} ${v is Long}"

// the type parameter after a non-generic one
suspend fun <T> g(a: Int, v: T): String = "$a $v ${kind(v)}"

// the type parameter as an extension receiver
suspend fun <T> T.h(): String = "$this ${kind(this)}"

// a generic member of a generic class: the receiver first, then the context
class Box<T>(val v: T) {
    suspend fun <R> pair(r: R): String = "$v ${kind(v)} $r ${kind(r)}"
}

fun main() = runBlocking {
    // an untyped constant of a non-default type: the type argument stays
    println(f<Long>(3))
    println(f(2.5f))
    println(f(3u))
    val n = 7
    println(g<Long>(n, 3))
    println(g(1, 4L))
    println(3L.h())
    println(Box(n).pair<Long>(5))
    // Go infers what Kotlin does: no type arguments
    println(f(3))
    println(f(2.5))
    println(f("s"))
    println(f(n))
    val l = 8L
    println(f(l))
    println(g(n, l))
    println(g(1, l))
    println(g(1, "x"))
    println(n.h())
    println(Box(l).pair(n))
    // a typed argument to a parameter instantiated with an interface (P-394)
    println(f<Any>(l))
}
