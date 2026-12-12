package core

import gokotlin.GoName

// An exported overload set: all but one name carries @GoName, the last one is plain `Show` (ADR-0030 #3)
@GoName("ShowInt")
fun show(n: Int): String = "n:$n"

fun show(s: String): String = "s:$s"

/**
 * Parses a user name.
 *
 * @param strict counts twice
 */
@GoName("ParseUser")
fun parse(s: String, strict: Boolean): Int {
    require(s.isNotEmpty()) { "empty" }
    return if (strict) s.length * 2 else s.length
}

// a class `Counter` and a top-level `counter`: the variable is named, not numbered
/** Counts up. */
class Counter(
    /** The current count. */
    @GoName("Value") var n: Int,
) {
    /** Adds one and returns the count. */
    @GoName("Bump")
    fun inc(): Int {
        n += 1
        return n
    }

    companion object {
        /** A counter that starts at 10. */
        @GoName("StartCounter")
        fun create(): Counter = Counter(10)
    }
}

/** The running tally. */
@GoName("Tally")
var counter = 0

@GoName("Pt")
class Point(val x: Int, val y: Int) {
    /** A point on the x axis. */
    @GoName("NewPtOnAxis")
    constructor(x: Int) : this(x, 0)

    fun sum(): Int = x + y
}

// the names of extensions and generic members are kept (ADR-0030 #14): String_shout, Box_map; @GoName renames any
fun String.shout(): String = uppercase() + "!"

@GoName("Whisper")
fun String.quiet(): String = lowercase()

class Box<T>(val item: T) {
    fun <R> map(f: (T) -> R): Box<R> = Box(f(item))

    @GoName("Apply")
    fun <R> transform(f: (T) -> R): R = f(item)
}

/** Two colours. */
enum class Color {
    /** The first colour. */
    RED,
    GREEN,
}

/** Knows its size. */
object Registry {
    fun size(): Int = 2
}

/** Something with a name. */
interface Named {
    /** The name. */
    fun name(): String
}

// `internal` is exported when the project has several Kotlin packages: Go has no module-internal visibility (ADR-0030 #2)
internal fun hidden(): Int = 42
