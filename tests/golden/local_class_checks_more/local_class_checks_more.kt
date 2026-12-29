// P-819: Kotlin's other checks of a class or function, inside a function body
interface Defaults1 { fun f(x: Int = 1): Int = x }
interface Defaults2 { fun f(x: Int = 2): Int = x }
interface One { fun g(): Int = 1 }
interface Two { fun g(): Int = 2 }
interface Ints { fun r(): Int }
interface Strings { fun r(): String }
interface Changing { var q: Int }
open class Fixed { val q: Int = 1 }
open class Open
class Closed
class Cell(var v: Int)

@Target(AnnotationTarget.CLASS)
annotation class OnClass

fun twoOfOneName() {
    class L {
        fun a() = 1
        fun a() = 2
        val p = 1
        val p = 2
    }
    println(L())
}

fun twoDefaults() = println(object : Defaults1, Defaults2 { override fun f(x: Int): Int = x })

fun twoImplementations() = println(object : One, Two { })

fun twoResultTypes() = println(object : Ints, Strings { })

fun valForVar() = println(object : Fixed(), Changing { })

fun finalSupertype() {
    class L : Closed()
    println(L())
}

fun twoSuperclasses() {
    class L : Open(), Fixed()
    println(L())
}

fun twoDelegates(a: One) {
    class L(b: Two) : One by a, Two by b
    println(L(object : Two { }))
}

fun suspendAndNot() {
    class L : () -> Int, suspend () -> Int {
        override fun invoke(): Int = 1
    }
    println(L())
}

fun toStringType() {
    class L {
        override fun toString(): Any = 1
    }
    println(L())
}

fun parentheses(c: Cell) {
    var x = 1
    (x) = 2
    (c.v) += x
}

fun annotatedExpression() = println(@OnClass 5)

fun main() = parentheses(Cell(1))
