// P-473: a temporary that is read once stays when its value or its effect would be another one at the read. Every line prints what Kotlin prints.
import go.flag.ContinueOnError
import go.flag.newFlagSet
import go.fmt.sscan
import go.log.slog.LevelInfo
import go.sync.WaitGroup
import go.time.Second

val log = mutableListOf<String>()

fun note(s: String): Int {
    log.add(s)
    return log.size
}

fun flush() {
    println(log.joinToString(","))
    log.clear()
}

class Counter(var n: Int) {
    val items = mutableListOf(1)

    fun bump(): Int {
        n++
        return n
    }

    fun grow(): Int {
        items.add(50)
        return items.size
    }
}

inline fun <T> late(x: T, block: () -> Unit): T {
    block()
    return x
}

inline fun ignore(x: Int): Int = 7
inline fun pick(c: Boolean, x: Int): Int = if (c) x else -1
inline fun both(c: Boolean, x: Int): Boolean = c && x > 0
inline fun swapped(a: Int, b: Int): Int = b * 100 + a
inline fun sum(n: Int, x: Int): Int {
    var s = 0
    for (i in 0 until n) s += x
    return s
}

inline fun later(x: Int): () -> Int = { x }
inline fun guarded(x: Int): Int = try { x } catch (e: Exception) { -99 }
inline fun textFirst(c: Counter, x: Int): String = "${c.n}:$x"
inline fun shadow(x: Int): Int {
    val n = 5
    return n + x
}

inline fun addTo(l: MutableList<Int>, x: Int) {
    l.add(x)
}

inline fun put(a: IntArray, i: Int, x: Int) {
    a[i] = x
}

var top = 1

fun setTop(v: Int) {
    top = v
}

// a `var` written between: by the body, by a called function, by a lambda that captures it
fun written() {
    var a = 1
    println(late(a) { a = 2 })
    val c = Counter(1)
    println(late(c.n) { c.n = 5 })
    println(late(c.n) { c.bump() })
    println(late(top) { setTop(9) })
    var b = 1
    val inc = {
        b += 10
        b
    }
    println(late(b) { inc() })
    println(swapped(b, inc()))
    println(swapped(inc(), b))
}

// a parameter that a `var` of the same name shadows
fun parameter(n: Int): Int {
    var n = n
    val r = late(n) { n = 50 }
    return r + n
}

// an argument with an effect: never read, read in one branch, read out of order, in a loop, in a lambda
fun effects() {
    println(ignore(note("ignored")))
    flush()
    println(pick(false, note("pick")))
    flush()
    println(both(false, note("both")))
    flush()
    println(swapped(note("a"), note("b")))
    flush()
    println(sum(3, note("loop")))
    flush()
    println(sum(0, note("empty loop")))
    flush()
    val f = later(note("lambda"))
    flush()
    println(f() + f())
    flush()
}

fun attempt(b: () -> Any?) {
    try {
        println(b())
    } catch (e: Exception) {
        println("failed after ${log.size}")
        log.clear()
    }
}

// an argument that fails: never read, read in one branch, in a `try` of the body, after or before an effect
fun failures(xs: IntArray) {
    attempt { ignore(xs[9]) }
    attempt { pick(false, xs[9]) }
    attempt { both(false, xs[9]) }
    attempt { guarded(xs[9]) }
    attempt { late(xs[9]) { note("block") } }
    attempt { swapped(xs[9], note("b")) }
    attempt { swapped(note("a"), xs[9]) }
    attempt { sum(0, xs[9]) }
}

fun others() {
    val n = 100
    println(shadow(n)) // the local `n` of the body is another variable
    val c = Counter(1)
    println(textFirst(c, c.bump()))
    addTo(c.items, c.grow())
    println(c.items)
    val a = intArrayOf(1, 2, 3)
    fun poke(): Int {
        a[0] = 77
        return 1
    }
    put(a, poke(), a[0])
    println(a.joinToString())
    for (i in 0 until 2) {
        val f = later(i)
        println(f())
    }
}

// a Go `*int` is an `Int?`, and Go writes it after the read (`flag.parse()`): the value, its text, a comparison, a conversion
fun boxes() {
    val fs = newFlagSet("t", ContinueOnError)
    val n = fs.int("n", 1, "")
    val s = fs.string("s", "a", "")
    val d = fs.duration("d", Second, "")
    if (n != null && s != null && d != null) {
        println(late(n) { fs.set("n", "7") })
        println(late(n + 1) { fs.set("n", "9") })
        println(late("<$s>") { fs.set("s", "b") })
        println(late(n == 9) { fs.set("n", "10") })
        println(late(d) { fs.set("d", "5s") })
    }
    println(late("$n") { fs.set("n", "13") })
    println(n?.let {
        fs.set("n", "14")
        it
    })
}

class Named(val name: String)
class Owner(val named: Named?)

fun sessionName(o: Owner): String = try {
    late(o.named!!.name) { log.add("body") }
} catch (e: NullPointerException) {
    "no name"
}

// a goroutine writes, `defer` writes, Go writes through a pointer
fun elsewhere() {
    println(sessionName(Owner(null)))
    println(sessionName(Owner(Named("bob"))))
    flush()
    var a = 1
    println(late(a) {
        val wg = WaitGroup()
        wg.add(1)
        go {
            a = 2
            wg.done()
        }
        wg.wait()
    })
    println(a)
    println(deferred(Counter(4)))
    var n = 1
    println(late(n + 1) { sscan("42", ptr(n)) })
    println(n)
    var level = LevelInfo
    println(late("$level") { level.unmarshalText("ERROR".encodeToByteArray()) })
    println(level)
}

fun deferred(c: Counter): Int {
    defer { println("deferred ${c.n}") }
    val r = late(c.n) {
        defer { c.n = 100 }
        c.n = 7
    }
    return r * 10 + c.n
}

fun main() {
    written()
    println(parameter(3))
    effects()
    failures(intArrayOf(1))
    others()
    boxes()
    elsewhere()
}
