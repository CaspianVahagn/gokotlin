// P-351 (Q820): a `when` with `is` branches on a `var` subject that a branch assigns. The type switch binds the narrowed value to a fresh `_t<n>`
// (never the subject's own name, which would shadow the `var`), and a branch that assigns the subject reads it with an assertion per use, so the
// assignment writes the variable and a later read sees the new value. A `val` subject, or a `var` that no branch assigns, keeps `switch v := v.(type)`.

import go.log.slog.Attr
import go.log.slog.string

sealed interface Shape
class Circle(val r: Int) : Shape
class Square(val side: Int) : Shape
data class Pt(val x: Int, val y: Int) : Shape

// the reproducer of Q820: Kotlin prints 2, then "after 2"
fun two(start: Any): String {
    var v: Any = start
    when (v) {
        is Int -> {
            v = v + 1
            println(v)
        }
        else -> {}
    }
    return "after " + v
}

// an assignment of another type (a Go compile error before)
fun otherType(start: Any): Any {
    var v: Any = start
    when (v) {
        is String -> v = v.length
        is Int -> v = "n" + v
        else -> {}
    }
    return v
}

// a read after the assignment in the same branch is the new value (Kotlin smart-casts it again, to the assigned type)
fun readAfter(start: Any): String {
    var v: Any = start
    val out = StringBuilder()
    when (v) {
        is Int -> {
            out.append(v * 10).append(' ')
            v = v + 5
            out.append(v * 10).append(' ')
            if (v > 7) out.append("big ")
            v++
            out.append(v)
        }
        is String -> {
            out.append(v.length).append(' ')
            v = v + "!"
            out.append(v)
        }
        else -> out.append("other")
    }
    return out.toString() + " / " + v
}

// one branch assigns, the others keep reading the narrowed binding (the fresh `_t<n>`, not `v`)
fun mixed(start: Any): String {
    var v: Any = start
    val s = when (v) {
        is Int -> { v = v * 2; "int " + v }
        is String -> "string " + v.length
        is Circle -> "circle " + v.r
        else -> "other"
    }
    return s + " -> " + describe(v)
}

fun describe(v: Any): String = when (v) {
    is Circle -> "Circle(" + v.r + ")"
    else -> v.toString()
}

// the default branch assigns: with `switch v := v.(type)` it wrote the binding, not the variable
fun defaultAssigns(start: Any): Any {
    var v: Any = start
    when (v) {
        is String -> println("string " + v.length)
        else -> v = 0
    }
    return v
}

// a class subject: a branch replaces the shape with another class
fun grow(start: Shape): String {
    var s: Shape = start
    when (s) {
        is Circle -> s = Square(s.r * 2)
        is Square -> { s = Circle(s.side + 1); println("square to circle " + s.r) }
        is Pt -> s = Pt(s.y, s.x)
    }
    return when (s) {
        is Circle -> "circle " + s.r
        is Square -> "square " + s.side
        is Pt -> "pt " + s.x + "," + s.y
    }
}

// in a loop: every iteration tests the current value
fun countDown(start: Any): String {
    var v: Any = start
    val out = StringBuilder()
    while (true) {
        when (v) {
            is Int -> {
                out.append(v).append(' ')
                v = if (v > 0) v - 1 else "done"
            }
            is String -> { out.append(v); break }
            else -> break
        }
    }
    return out.toString()
}

// a nested `when` on the same subject: the inner branch assigns
fun nested(start: Any): Any {
    var v: Any = start
    when (v) {
        is Shape -> when (v) {
            is Circle -> v = v.r + 100
            else -> v = "shape"
        }
        is String -> println("nested string " + v)
        else -> {}
    }
    return v
}

// an assignment inside a lambda that the branch runs (inlined: `run`), and a plain `if (v is Int)` on a var
fun inLambda(start: Any): Any {
    var v: Any = start
    when (v) {
        is Int -> run { v = (v as Int) + 1000 }
        else -> {}
    }
    if (v is Int) {
        v = v + 1
        println("if " + v)
    }
    return v
}

// a Go struct case (`case slog.Attr, *slog.Attr`), and a nullable subject that a branch sets to null
fun goStruct(start: Any): String {
    var v: Any = start
    when (v) {
        is Attr -> { println("attr " + v.key); v = v.key + "!" }
        else -> {}
    }
    return v.toString()
}

fun nullable(start: Any?): String {
    var v: Any? = start
    when (v) {
        is String -> { println("string " + v.length); v = null }
        null -> v = "was null"
        else -> {}
    }
    return "" + v
}

// a `val` subject: the readable form is kept
fun readable(x: Any): String {
    val v: Any = x
    return when (v) {
        is Int -> "int " + (v + 1)
        is String -> "string " + v.length
        else -> "other"
    }
}

// a `var` that no branch assigns (only after the `when`): the readable form too
fun notAssigned(x: Any): String {
    var v: Any = x
    val s = when (v) {
        is Int -> "int " + (v + 1)
        else -> "other"
    }
    v = "later"
    return s + " " + v
}

fun main() {
    println(two(1))
    println(two("x"))
    println(otherType("abc"))
    println(otherType(7))
    println(otherType(2.5))
    println(readAfter(1))
    println(readAfter(3))
    println(readAfter("hi"))
    println(readAfter(1.5))
    println(mixed(21))
    println(mixed("four"))
    println(mixed(Circle(3)))
    println(mixed(true))
    println(defaultAssigns("abc"))
    println(defaultAssigns(5))
    println(grow(Circle(2)))
    println(grow(Square(4)))
    println(grow(Pt(1, 2)))
    println(countDown(3))
    println(countDown("now"))
    println(countDown(1.0))
    println(nested(Circle(1)))
    println(nested(Square(2)))
    println(nested("s"))
    println(inLambda(1))
    println(inLambda("x"))
    println(goStruct(string("k", "v")))
    println(goStruct(1))
    println(nullable("abc"))
    println(nullable(null))
    println(nullable(2))
    println(readable(41))
    println(readable("abc"))
    println(notAssigned(1))
}
