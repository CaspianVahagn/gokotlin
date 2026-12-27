package lib

import lib.util.Tag

// P-198d: a library compiled alone for the demand in library_mode_demand.library

/** A program uses it as a map key: the key struct (and the one of Tag, which it holds). */
data class Point(val x: Int, val y: Int, val tag: Tag)

/** A program star-projects it: the erased interface. */
class Box<T>(val value: T) {
    fun describe(): String = "Box($value)"
}

/** A program names it as `::twice`: its Go function. */
inline fun twice(x: Int): Int = x * 2

/** Not demanded: no Go function. */
inline fun thrice(x: Int): Int = x * 3

private val defaultGreeting = "hello"
private fun suffix() = "!"

/** A program calls it without `greeting`: the helper of the default, which names private declarations. */
fun greet(name: String, greeting: String = defaultGreeting + suffix()): String = "$greeting, $name"

/** P-390: a program calls it without `tag`: the helper of a default that calls a private inline function evaluates the inlined body. */
fun tagged(s: String, tag: String = wrap(s)): String = tag
@Suppress("NOTHING_TO_INLINE")
private inline fun wrap(s: String): String = "<" + s + suffix() + ">"

/** Not demanded: no helper. */
fun farewell(name: String, word: String = defaultGreeting): String = "$word, $name"

private val defaultOwner = "nobody"

class Cart(val owner: String = defaultOwner) {
    private val defaultQty = 1
    private val items = ArrayList<String>()

    /** The member form `Cart_Add` of the demand. */
    fun add(item: String, qty: Int = defaultQty): Int {
        items.add(item)
        return qty
    }
}

// P-654: the program uses the companion of Started as a value, the one of Idle stays in the library
class Started {
    companion object {
        init { println("started") }
    }
}

class Idle {
    companion object {
        init { println("idle") }
    }
}
