package lib

// P-198b: the header of a library (docs/research/2026-12-p198-header-spike.md, Q1): defaults, private declarations they name, overloads, clashes, inline, internal, inferred types

import kotlin.math.max

/** Greets [name]: a default that names private declarations, which the header keeps. */
fun greet(name: String, greeting: String = defaultGreeting + suffix()) = "$greeting $name"

private val defaultGreeting = "hello"
private fun suffix() = "!"

// nothing of the API names it: not in the header
private fun unused() = 42

// a private class that a kept private value names in its type
private class Tone(val word: String)
private val tone = Tone("hey")

fun shout(name: String, word: String = tone.word) = word.uppercase() + " " + name

// overloads: the Go names are mangled
fun show(x: Int) = "int $x"
fun show(x: String) = "string $x"

// a clash: the class keeps `Data`, the function is `Data_2`
class Data(val n: Int)
fun data() = Data(1)

// an inline function keeps its body, and the @PublishedApi helper it calls is kept
inline fun twice(block: () -> Int): Int = block() + helper(block())

@PublishedApi
internal fun helper(x: Int) = x

// internal: kept with its modifier, so that a program still gets "internal in the dependency"
internal fun secret() = 7

const val LIMIT = 10
private const val BASE = 2
const val DOUBLE = BASE * LIMIT

// inferred types are written out
fun numbers() = listOf(1, 2, max(3, 4))
val table = mapOf("a" to 1)

// a field, a field with a private setter, an accessor property, a lateinit
class Counter(start: Int) {
    var count = start
        private set
    val doubled: Int get() = count * 2
    lateinit var label: String

    init {
        require(start >= 0)
    }

    fun inc() {
        count++
        label = "c$count"
    }
}

@Throws(IllegalStateException::class)
fun parse(s: String): Int = s.toInt()
