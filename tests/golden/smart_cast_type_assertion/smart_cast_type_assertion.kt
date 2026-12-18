// P-344 (GM-07 suggestion 7): a cast that a dominating `is` guarantees is a plain Go type assertion `x.(T)`, not `rt.As[T](x, "T")`.

interface Shape {
    fun area(): Int
}

interface Rejecter {
    fun rejects(at: Int): Boolean
}

open class Base(val tag: String)

class Sq(val side: Int) : Base("sq"), Shape, Rejecter {
    override fun area(): Int = side * side
    override fun rejects(at: Int): Boolean = at > side
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r
}

sealed class Node

class Leaf(val v: Int) : Node()

class Fork(val l: Node, val r: Node) : Node()

fun sum(n: Node): Int = when (n) {
    is Leaf -> n.v
    is Fork -> sum(n.l) + sum(n.r)
}

fun describe(x: Any): String {
    if (x is Shape) return "shape " + x.area()
    return when (x) {
        is Int -> "int " + (x + 1)
        is String -> "str " + x.length
        is Base -> "base " + x.tag
        else -> "other"
    }
}

fun big(x: Any): Boolean = x is Shape && x.area() > 3

fun guarded(x: Any?): Int {
    if (x !is Shape) return -1
    return x.area()
}

// An explicit `as` that the `is` before it makes redundant (Kotlin warns: no cast needed).
fun redundant(x: Shape): Boolean {
    if (x is Rejecter) {
        return (x as Rejecter).rejects(2)
    }
    return false
}

fun redundantWhen(x: Any): Int = when (x) {
    is Shape -> (x as Shape).area()
    else -> 0
}

fun afterGuard(x: Shape): Boolean {
    if (x !is Rejecter) return false
    return (x as Rejecter).rejects(3)
}

fun afterThrowGuard(x: Shape): Boolean {
    if (!(x is Rejecter)) {
        throw IllegalArgumentException("no rejecter")
    }
    return (x as Rejecter).rejects(0)
}

fun conjunction(x: Shape): Boolean = x is Rejecter && (x as Rejecter).rejects(4)

fun disjunction(x: Shape): Boolean = x !is Rejecter || (x as Rejecter).rejects(5)

fun laterBranch(x: Shape): Int = when {
    x !is Rejecter -> 0
    (x as Rejecter).rejects(6) -> 1
    else -> 2
}

fun subjectWhen(x: Shape): Boolean = when (x) {
    is Rejecter -> (x as Rejecter).rejects(7)
    else -> false
}

fun alias(x: Shape): Boolean {
    val y = x
    if (y is Rejecter) {
        return (x as Rejecter).rejects(8)
    }
    return false
}

fun inLambda(x: Shape): Boolean {
    if (x is Rejecter) {
        val f = { (x as Rejecter).rejects(9) }
        return f()
    }
    return false
}

fun subclassTest(x: Shape): Boolean {
    if (x is Sq) {
        return (x as Rejecter).rejects(10)
    }
    return false
}

fun text(x: Any): Int = if (x is String) (x as String).length else 0

// The negative cases: nothing proves these casts, so they stay checked (the assertion of the site and `rt.CastFail` since P-384) with their ClassCastException.
fun unchecked(x: Shape): Boolean = (x as Rejecter).rejects(1)

fun allReject(xs: List<Shape>, at: Int): Boolean {
    for (x in xs) {
        if (!(x as Rejecter).rejects(at)) return false
    }
    return true
}

fun notLeaving(x: Shape): Int {
    if (x !is Rejecter) {
        println("not a rejecter")
    }
    return try {
        if ((x as Rejecter).rejects(1)) 1 else 0
    } catch (e: ClassCastException) {
        -3
    }
}

fun mutable(start: Any): Int {
    var v = start
    if (v is Shape) {
        v = "text"
        return try {
            (v as Shape).area()
        } catch (e: ClassCastException) {
            -4
        }
    }
    return 0
}

var current: Any = Sq(1)

fun reassigned(): Int {
    var y: Any = Circle(1)
    if (y is Shape) {
        y = "no longer a shape"
    }
    return try {
        (y as Shape).area()
    } catch (e: ClassCastException) {
        -2
    }
}

fun main() {
    println(sum(Fork(Leaf(1), Fork(Leaf(2), Leaf(3)))))
    println(describe(Sq(3)))
    println(describe(41))
    println(describe("abc"))
    println(describe(Base("b")))
    println(describe(2.5))
    println(big(Circle(1)))
    println(big("x"))
    println(guarded(Sq(4)))
    println(guarded(null))
    println(redundant(Sq(1)))
    println(redundant(Circle(1)))
    println(redundantWhen(Circle(2)))
    println(redundantWhen("no"))
    println(unchecked(Sq(0)))
    try {
        println(unchecked(Circle(1)))
    } catch (e: ClassCastException) {
        println("ClassCastException")
    }
    println(allReject(listOf(Sq(1), Sq(2)), 5))
    println(reassigned())
    println(afterGuard(Sq(1)))
    println(afterGuard(Circle(1)))
    println(afterThrowGuard(Sq(1)))
    try {
        afterThrowGuard(Circle(1))
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    println(conjunction(Sq(9)))
    println(disjunction(Circle(1)))
    println(disjunction(Sq(9)))
    println(laterBranch(Circle(1)))
    println(laterBranch(Sq(1)))
    println(laterBranch(Sq(9)))
    println(subjectWhen(Sq(1)))
    println(alias(Sq(1)))
    println(inLambda(Sq(1)))
    println(subclassTest(Sq(20)))
    println(text("four"))
    println(text(4))
    println(notLeaving(Circle(1)))
    println(mutable(Circle(1)))
    val c = current
    if (c is Sq) println(c.side)
}
