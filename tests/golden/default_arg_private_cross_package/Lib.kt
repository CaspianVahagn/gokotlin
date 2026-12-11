package lib

import util.px

// P-230: defaults that name declarations Go does not export (private, protected), called from another package (App.kt)

private val defaultGreeting = "hello"
private fun suffix() = "!"
private var calls = 0
internal val separator = ", "

fun greet(name: String, greeting: String = defaultGreeting + suffix()) = "$greeting $name"

// an earlier parameter, and a default of another function of this package inside the default
fun banner(title: String, width: Int = title.length + pad(), fill: String = decorate("=")) = fill.repeat(width) + " " + title
private fun pad() = 2
fun decorate(s: String, mark: String = suffix()) = s + mark

// the default runs after the passed arguments, also when it is left of them
fun order(a: String, b: String = next("b"), c: String) = "$a $b $c"
private fun next(tag: String): String { calls++; println("default $tag #$calls"); return tag + calls }

// internal is exported in a multi-package build: copied as it is
fun joined(a: String, b: String, sep: String = separator) = a + sep + b

// an extension function
fun String.shout(mark: String = suffix() + suffix()) = uppercase() + mark

// a lambda in the default
fun produce(make: () -> String = { defaultGreeting + suffix() + suffix() }) = make()

class Counter(private val start: Int) {
    private fun step() = 2
    // a private member through the receiver
    fun next(by: Int = step() * start) = start + by
}

class Config(val name: String, val port: Int = basePort + 1)
private const val basePort = 8079

object Registry {
    private val prefix = "reg:"
    fun key(id: Int, p: String = prefix + id) = p
}

class Unit2 {
    companion object {
        private val base = 100
        fun of(n: Int = base) = n * 2
    }
}

open class Shape(val sides: Int = defaultSides)
private val defaultSides = 4

open class Base {
    protected fun tag() = "base"
    fun label(t: String = tag() + "-label") = t
}

// a default that calls another package's function with a default of its own
fun size(n: Int, label: String = px(n) + suffix()) = label

// a same-package call keeps the copied default
fun localUse() = greet("lib")

// a user function with the name of a helper keeps it (the helper is GreetDefaultGreeting_2)
fun greetDefaultGreeting() = "the user's own"

// inlined into the program: the call of greet is then one of another package
inline fun greetTwice(n: String) = greet(n) + " / " + greet(n)
