import go.os.exec.command

// P-274 (Q672): the elements of a vararg literal are evaluated left to right as in Kotlin. Go evaluates the operands of a composite literal (`[]int{n, inc()}`)
// in an unspecified order relative to the calls in it (gc reads `n` after `inc()`), so an element that reads something a later element's call may change is
// spilled to a temporary first: a `var` a lambda assigns, a `var` top-level property, an array element, a `var` field. Plain call arguments follow the same rule.

var top = 0

fun bump(): Int {
    top++
    return top
}

class Box(var v: Int) {
    val fixed = v

    fun inc(): Int {
        v++
        return v
    }

    // a read of the receiver's own field before a call in the same literal
    fun both(): List<Int> = listOf(v, inc())
}

open class Base(var w: Int)

class Derived(w: Int) : Base(w) {
    fun grow(): Int {
        w += 10
        return w
    }
}

fun pair(a: Int, b: Int) = "$a,$b"

fun all(vararg xs: Int): List<Int> = xs.toList()

fun lead(first: Int, vararg xs: Int) = "$first ${xs.toList()}"

fun main() {
    // the repro: a `var` a lambda assigns
    var n = 0
    val inc = { n++; n }
    println(listOf(n, inc()))
    println(arrayOf(n, inc()).toList())
    println(intArrayOf(n, inc()).toList())
    println(listOf(n, n + 1, inc(), n))
    // map literals: the key and the value of an `a to b` entry are operands of their own (keys in Go's print order, a Go map has no insertion order)
    println(mapOf("a" to n, "b" to inc()))
    println(mapOf(n to "k", inc() to "m"))
    println(mutableMapOf("a" to n, "b" to inc()))
    println(setOf(n, inc()))
    println(pair(n, inc()))
    // a `var` top-level property
    println(listOf(top, bump()))
    println(pair(top, bump()))
    // an array element
    val xs = intArrayOf(1, 2)
    val setX = { xs[0] += 10; 0 }
    println(listOf(xs[0], setX()))
    println(pair(xs[0], setX()))
    // a spread: the array is read (and copied) before a later element runs
    var arr = intArrayOf(1, 2)
    val swap = { arr = intArrayOf(8, 9); 0 }
    println(all(*arr, swap()))
    val ys = intArrayOf(1, 2)
    val setY = { ys[0] = 5; 0 }
    println(all(*ys, setY()))
    // a field (a `var` member property), also an inherited one and the receiver's own
    val b = Box(1)
    println(listOf(b.v, b.inc()))
    println(pair(b.v, b.inc()))
    println(b.both())
    val d = Derived(1)
    println(listOf(d.w, d.grow()))
    println(pair(d.w, d.grow()))
    // a field of a Go struct (`exec.Cmd.Dir`)
    val cmd = command("true")
    cmd.dir = "a"
    val setDir = { cmd.dir = "b"; 0 }
    println(listOf(cmd.dir, setDir()))
    // a string template is an operand list as well; an `Int` there is the call `strconv.Itoa(b.V)`, which Go runs before `b.Inc()` (P-275): no temporary
    println("${b.v} ${b.inc()}")
    // a nested literal is one element; an argument before the vararg of its call
    println(listOf(listOf(n), listOf(inc())))
    println(lead(n, inc(), n))
    // nothing to spill: no call after the read, a `val` field, a `var` nobody else assigns, constants
    var plain = 5
    plain++
    println(listOf(inc(), n))
    println(listOf(b.fixed, b.inc()))
    println(listOf(plain, bump(), 3))
    println(mapOf("a" to 1, "b" to bump()))
    println(listOf(n, b.v, top, xs[1]))
    println("${b.v} ${n} ${b.fixed}")
}
