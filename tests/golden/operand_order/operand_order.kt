// P-476 (Q1170): the operands of a call are evaluated left to right. A read that a later call may change is copied, and then every operand before it that runs code comes before the copy.
// `log` holds the order of the calls; every line prints what Kotlin/JVM prints.
val log = mutableListOf<String>()

class A(var x: Int) {
    val arr = intArrayOf(10)
    val xs = mutableListOf(20)
    val m = mutableMapOf("k" to 30)
    var next: A? = null
    var ratio = 0

    // changes everything that a read beside the call may see
    fun bump(by: String): Int {
        log.add(by)
        x++
        arr[0]++
        xs[0]++
        xs.add(x)
        m["k"] = x
        top++
        return x
    }

    fun self(by: String): A {
        bump(by)
        return this
    }

    fun three(p: Int, q: Int, r: Int): String = "$p/$q/$r"
    infix fun with(p: Int): String = "$x/$p"
}

class Three(val p: Int, val q: Int, val r: Int) {
    override fun toString(): String = "$p/$q/$r"
}

class Loud(val a: A) {
    val n = a.bump("ctor")
    override fun toString(): String = "loud" + a.bump("text")
}

var top = 0

fun e(a: A): Int = a.bump("e")
fun g(a: A): Int = a.bump("g")
fun f(p: Int, q: Int, r: Int): String = "$p/$q/$r"
fun flags(p: Boolean, q: Boolean, r: Boolean): String = "$p/$q/$r"
fun many(vararg p: Int): String = p.joinToString("/")
fun two(p: Int, q: Int): String = "$p/$q"
fun withDefault(p: Int, q: Int, r: Int, s: Int = top): String = "$p/$q/$r/$s"

fun readsMiddle(p: Int, q: Int, r: Int, s: Int = q + q): String = "$p/$q/$r/$s"
fun readsLast(p: Int, q: Int, r: Int, s: Int = r + r): String = "$p/$q/$r/$s"
fun left(p: Int = top, q: Int, r: Int): String = "$p/$q/$r"
fun leftRuns(p: Int = tick(), q: Int, r: Int = 0): String = "$p/$q/$r"
fun tick(): Int = ++top

fun lists(p: List<Int>, q: Int, r: Int): String = "$p/$q/$r"

fun show(name: String, got: Any?) {
    println("$name $got ${log.joinToString(",")}")
    log.clear()
}

fun calls() {
    show("positional", A(0).let { a -> f(e(a), a.x, g(a)) })
    val a = A(0)
    show("function", f(e(a), a.x, g(a)))
    show("named", f(r = e(a), p = a.x, q = g(a)))
    show("constructor", Three(e(a), a.x, g(a)))
    show("member", a.three(e(a), a.x, g(a)))
    show("receiver", a.self("recv").three(a.x, g(a), a.x))
    show("receiver read", a.self("recv").x + a.x * 100 + g(a) * 10000)
    show("infix", a.self("recv") with g(a))
    show("vararg", many(e(a), a.x, g(a)))
    show("list", listOf(e(a), a.x, g(a)))
    show("array", arrayOf(e(a), a.x, g(a)).joinToString("/"))
    show("map", mapOf(e(a) to a.x, -1 to g(a)))
    show("pair", (e(a) to a.x).first + g(a))
    show("triple", Triple(e(a), a.x, g(a)))
    show("template", "${e(a)}/${a.x}/${g(a)}")
    show("plus", e(a).toString() + a.x + g(a))
    show("operators", e(a) + a.x * 100 + g(a) * 10000)
    show("compare", e(a) + a.x < g(a))
    show("default", withDefault(e(a), a.x, g(a)))
    show("nested", f(e(a), two(e(a), a.x).length + a.x, g(a)))
    show("three calls", f(e(a) + a.x, a.x, g(a)))
    show("object", f(Loud(a).n, a.x, g(a)))
    show("text", "${Loud(a)} ${a.x} ${g(a)}")
}

fun reads() {
    val a = A(0)
    a.next = a
    show("element", f(e(a), a.arr[0], g(a)))
    show("list element", f(e(a), a.xs[0], g(a)))
    show("size", f(e(a), a.xs.size, g(a)))
    show("map entry", f(e(a), a.m["k"]!!, g(a)))
    show("top-level", f(e(a), top, g(a)))
    show("path", f(e(a), a.next!!.x, g(a)))
    var n = 0
    val inc = {
        log.add("inc")
        n++
        n
    }
    show("captured", f(inc(), n, inc()))
    show("captured first", f(n, inc(), n))
    show("and", flags(e(a) > 0 && a.x > 2, a.x > 3, g(a) > 0))
    show("or", flags(e(a) < 0 || g(a) > 0, a.x > 3, e(a) > 0 || g(a) > 0))
    show("branch", f(e(a), a.x, if (a.x > 0) g(a) else 0))
}

// a statement whose operands are such a list, and the return of one
fun result(a: A): Int = e(a) - a.x * 100 + g(a) * 10000

fun assignments() {
    val a = A(0)
    a.x = e(a) + a.x * 100 + g(a) * 10000
    show("assign", a.x)
    a.x = 1
    a.x += e(a)
    show("compound", a.x)
    a.arr[e(a) - e(a) + 1] = a.x + g(a)
    show("element", a.arr[0])
    a.xs.add(1, g(a) + a.x)
    show("insert", a.xs)
    a.m["n" + e(a)] = a.x * 100 + g(a)
    show("entry", a.m)
    show("return", result(a))
}

// the index of a slice is read before the bound that changes it
fun slices() {
    val xs = mutableListOf(1, 2, 3, 4)
    var i = 1
    val back = {
        i = 0
        3
    }
    show("sub list", xs.subList(i, back()))
    i = 1
    show("insert at", xs.also { it.add(i, back()) })
    i = 1
    show("own index", xs.subList(i, ++i))
}

// what fails first ends the list: no call after it runs
fun failures() {
    val a = A(0)
    try {
        show("no", f(e(a), a.x / a.ratio, g(a)))
    } catch (x: ArithmeticException) {
        show("division", a.x)
    }
    try {
        show("no", f(e(a), a.arr[7], g(a)))
    } catch (x: IndexOutOfBoundsException) {
        show("index", a.x)
    }
}

// the order is right already: no temporary
fun plain(a: A, n: Int) {
    val k = 3
    show("one call last", f(n, k, g(a)))
    show("reads after calls", f(e(a), g(a), a.x))
    show("reads only", f(a.x, a.arr[0], a.xs[0]))
    show("inside a call", f(two(a.x, n).length, e(a), g(a)))
    show("copy of a list", lists(a.xs.toList(), a.x, g(a))) // the copy reads the list and runs nothing: only `a.x` is copied
}

// a default that reads a parameter, or stands left of a passed argument, moves arguments into temporaries: the ones evaluated before them come first
fun defaults() {
    val a = A(0)
    show("reads the middle", readsMiddle(e(a), a.x, g(a)))
    var n = 1
    val more = {
        n++
        g(a)
    }
    show("captured", readsLast(e(a), n, more()))
    show("captured, left", left(q = n, r = more()))
    show("left runs", leftRuns(q = top))
    var own = 1
    show("own write", readsLast(own, 0, ++own))
    show("only reads", readsLast(n, own, a.x)) // nothing runs: no order to keep
}

fun main() {
    calls()
    defaults()
    reads()
    assignments()
    slices()
    failures()
    plain(A(0), 2)
}
