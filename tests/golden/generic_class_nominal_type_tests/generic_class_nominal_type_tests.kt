// P-361 (Q844): `is Box<*>` / `as Box<*>` / `as? Box<*>` / `when` of a generic final, open or sealed class answer as Kotlin does (nominally): the
// erased interface `BoxAny` (ADR-0021) carries the class's marker method, which only instantiations of the class (and subclasses) have.

class Box<T>(val v: T) {
    fun describe(): String = "box " + v + " " + isBox()

    // a private member named like the marker is renamed, the marker keeps its name
    private fun isBox(): String = "user isBox"
}

// the same erased members as Box (`VAny() any`), no relation
class Other<T>(val v: T)

// no generic, a method with the Go signature of Box's erased member
class Fake {
    fun vAny(): Any? = "fake"
}

// no erased member at all: `TagAny` was the empty interface
class Tag<T>

// an empty open generic class and its subclasses
open class Node<T>

class Leaf<T> : Node<T>()

class IntNode : Node<Int>()

// an open class and a final class with the same erased members
open class Shelf<T>(val item: T) {
    open fun title(): String = "shelf"
}

class Books(n: Int) : Shelf<Int>(n) {
    override fun title(): String = "books"
}

class Rack<T>(val item: T) {
    fun title(): String = "rack"
}

// a sealed generic class
sealed class Res<T>

class Ok<T>(val v: T) : Res<T>()

class Err<T>(val why: String) : Res<T>()

// a generic data class and a nested generic class
data class Duo<A, B>(val a: A, val b: B)

class Outer {
    class Slot<T>(val v: T)
}

fun kind(x: Any): String = when (x) {
    is Box<*> -> "box " + x.v
    is Other<*> -> "other " + x.v
    is Tag<*> -> "tag"
    is Shelf<*> -> "shelf " + x.title() + " " + x.item
    is Rack<*> -> "rack " + x.item
    is Node<*> -> "node"
    is Res<*> -> "res"
    is Duo<*, *> -> "duo " + x.a + " " + x.b
    is Outer.Slot<*> -> "slot " + x.v
    else -> "other"
}

fun isBox(x: Any?): Boolean = x is Box<*>

fun castBox(x: Any): String =
    try {
        "box " + (x as Box<*>).v
    } catch (e: ClassCastException) {
        "CCE Box"
    }

fun castTag(x: Any): String =
    try {
        (x as Tag<*>)
        "tag"
    } catch (e: ClassCastException) {
        "CCE Tag"
    }

fun safeBox(x: Any): Box<*>? = x as? Box<*>

inline fun <reified T> isA(x: Any): Boolean = x is T

fun main() {
    val values = listOf<Any>(Box(1), Box("s"), Box<String?>(null), Other(2), Fake(), Tag<Int>(), Tag<String>(), Node<Int>(), Leaf<String>(), IntNode(),
        Shelf(true), Books(3), Rack('r'), Ok(1), Err<String>("no"), Duo(1, "one"), Outer.Slot(2.5), "plain", 7, listOf(1))
    for (v in values) println(kind(v))

    // the cases of the ticket: the same erased members, the empty interface
    println(isBox(Other(1)))
    println(isBox(Fake()))
    println(isBox(null))
    println(isBox(Box(1)))
    println(values.map { it is Tag<*> })
    println(values.map { it is Node<*> })
    println(values.map { it is Shelf<*> })
    println(values.map { it is Res<*> })
    println(values.map { it is Duo<*, *> })
    println(values.map { it is Outer.Slot<*> })
    println(values.count { it is Box<*> })
    println((Rack(1) as Any) !is Shelf<*>)
    println(values.filterIsInstance<Box<*>>().size)
    println(values.filterIsInstance<Node<*>>().size)
    println(isA<Box<*>>(values[4]))
    println(isA<Tag<*>>(values[5]))

    // as: Kotlin's ClassCastException
    println(castBox(Box(4)))
    println(castBox(Other(4)))
    println(castBox(Fake()))
    println(castTag(Tag<Int>()))
    println(castTag("tag"))
    println(castTag(Node<Int>()))

    // as?: null for what is no instance
    println(safeBox(Box("x"))?.describe())
    println(safeBox(Other("x")) == null)
    println(safeBox(Fake()) == null)
    println((Leaf<Int>() as Any as? Node<*>) != null)
    println(("leaf" as Any as? Node<*>) == null)
}
