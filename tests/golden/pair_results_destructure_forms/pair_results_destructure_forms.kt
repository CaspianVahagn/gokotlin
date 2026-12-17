// P-366 (MK-37): destructuring a function with pair results (P-349) through `var` and through an `if` / `when` reads the Go results: `a, b := f()`,
// `var a, b int; if c { a, b = F() } else { a, b = G() }`; no pair is made.

interface Node { fun name(): String }
class Leaf(val label: String) : Node { override fun name() = "leaf $label" }

var ticks = 0
fun tick(): Int { ticks++; return ticks }

fun split(n: Int): Pair<Int, Int> = n / 2 to n - n / 2
fun spread(n: Int): Pair<Int, Int> = Pair(n * 10, n * 100)
fun ticked(): Pair<Int, Int> = Pair(tick(), tick())
fun parts(n: Long): Triple<Long, Long, Long> = Triple(n, n + 1, n + 2)
fun entry(s: String): Pair<String, Int>? = if ('=' in s) s.substringBefore('=') to s.substringAfter('=').toInt() else null
fun leafAt(i: Int): Pair<Node, Long>? = if (i % 2 == 0) Leaf("even $i") to i.toLong() else null

// `var (a, b) = f()`: `a, b := Split(n)`, the variables change later
fun varForm(n: Int): Int {
    var (a, b) = split(n)
    a += 10
    b *= 2
    return a + b
}

// `var (_, b)` and a Triple with a hole
fun varHoles(n: Long): Long {
    var (_, b) = split(n.toInt())
    b++
    var (x, _, z) = parts(n)
    x -= z
    return b + x
}

// `var` with an elvis that jumps: the niche and the `ok` flag
fun varElvis(lines: List<String>): Int {
    var total = 0
    for (l in lines) {
        var (k, v) = entry(l) ?: continue
        if (k.isEmpty()) k = "?"
        v *= 2
        total += v + k.length
    }
    for (i in 0 until 4) {
        var (leaf, w) = leafAt(i) ?: continue
        w += 1
        leaf = Leaf("again")
        total += w.toInt() + leaf.name().length
    }
    return total
}

// `if` whose branches are both calls
fun ifCalls(c: Boolean, n: Int): Int {
    val (a, b) = if (c) split(n) else spread(n)
    return a * 1000 + b
}

// `when` with a call, a `to`, a `Pair(...)` literal and a block that ends in a call
fun whenForms(n: Int): String {
    val (q, r) = when {
        n < 0 -> 0 to -n
        n == 0 -> Pair(tick(), tick())
        n % 2 == 0 -> split(n)
        else -> { println("odd $n"); spread(n) }
    }
    return "$q/$r"
}

// a branch that throws assigns nothing
fun whenThrows(n: Int): Int {
    val (a, b) = when (n) {
        1 -> split(10)
        2 -> 7 to 8
        else -> throw IllegalArgumentException("bad $n")
    }
    return a - b
}

// `var` through an `if`, a Triple, and a `_`
fun varIf(c: Boolean): Long {
    var (x, _, z) = if (c) parts(1) else Triple(5L, 6L, 7L)
    x += z
    var (p, q) = if (!c) split(9) else ticked()
    p -= q
    return x + p
}

// nested: an `if` inside a branch of a `when`
fun nested(n: Int, c: Boolean): Int {
    val (a, b) = when {
        n > 5 -> if (c) split(n) else spread(n)
        else -> n to n
    }
    return a + b
}

// a branch with a local of the same name as a component: the branch's own variable, the component is assigned at the end
fun shadow(c: Boolean): Int {
    val (a, b) = if (c) { val a = 41; a + 1 to a } else split(3)
    return a * 100 + b
}

// the evaluation order of a literal's components (the reads before the calls)
fun order(): String {
    ticks = 0
    val (a, b) = if (ticks == 0) ticks to tick() else split(1)
    val (c, d) = if (ticks > 0) Pair(tick(), ticks) else split(1)
    return "$a $b $c $d"
}

// a nullable form: the `if` gives a nullable pair, the elvis jumps
fun nullableIf(lines: List<String>, c: Boolean): Int {
    var total = 0
    for (l in lines) {
        val (k, v) = (if (c) entry(l) else entry(l.reversed())) ?: continue
        total += v + k.length
    }
    return total
}

// a component read in a lambda (Go captures the variable)
fun captured(c: Boolean): () -> Int {
    var (a, b) = if (c) split(4) else spread(4)
    val f = { a + b }
    a = 100
    return f
}

// a component that is never read: `_ = b`
fun unused(c: Boolean): Int {
    val (a, b) = if (c) split(6) else spread(6)
    return a
}

// a destructuring inside a branch: `x, y := Split(n)` there, then the branch's literal
fun inner(c: Boolean, n: Int): Int {
    val (a, b) = if (c) { val (x, y) = split(n); y to x } else spread(n)
    return a * 10 + b
}

// a branch that reads a variable of a component's name (Kotlin reads the outer one there; in Go the component would be in scope): keeps the pair
fun outerName(c: Boolean): Int {
    val a = 7
    if (a > 0) {
        val (a, b) = if (c) a to 1 else split(4)
        return a * 10 + b
    }
    return 0
}

// a `try` keeps the pair (its branches are a closure in Go); a branch with an elvis as well
fun kept(c: Boolean, s: String): Int {
    val (a, b) = try { if (c) split(9) else throw IllegalStateException("no") } catch (e: IllegalStateException) { -1 to -2 }
    val (k, v) = if (c) entry(s) ?: ("none" to 0) else "else" to 1
    return a + b + v + k.length
}

// members: an interface method with two implementations, a covariant override (non-null of a nullable root) through its class, a generic function
interface Opener { fun open(line: String): Pair<Node, Int>? }
class LeafOpener : Opener { override fun open(line: String): Pair<Node, Int>? = if (line.isBlank()) null else Leaf(line) to line.length }
class FixedOpener : Opener { override fun open(line: String): Pair<Node, Int> = Leaf("fixed") to 0 }
fun <A, B> swap(p: Pair<A, B>): Pair<B, A> = p.second to p.first

fun members(o: Opener, f: FixedOpener, c: Boolean, line: String): String {
    // the covariant override's niche form: its values, the niche is never nil; a literal whose first component is a subclass
    val (n, len) = if (c) f.open(line) else Leaf("lit") to 1
    // the generic function: `a, b = Swap(...)`
    var (x, y) = if (c) swap(1 to "one") else "two" to 2
    x += "!"
    // the interface method: the niche `Node`, a `null` branch, the elvis jumps
    val (node, size) = (if (line.length > 1) o.open(line) else null) ?: return "${n.name()} $len $x $y none"
    return "${n.name()} $len $x $y ${node.name()} $size"
}

// nullable forms: a literal in an `ok` form (`, true`), a call without null in an `ok` form (`_t1 = true`), an undeclared niche (a temporary holds it)
fun okForms(lines: List<String>, c: Boolean): String {
    val sb = StringBuilder()
    for (l in lines) {
        val (k, v) = (if (c) entry(l) else "lit" to l.length) ?: continue
        sb.append("$k:$v ")
    }
    for (l in lines) {
        val (k, v) = (if (l.length > 2) entry(l) else Pair(l, 0)) ?: break
        sb.append("$k=$v ")
    }
    for (i in 0 until 5) {
        val (_, w) = (if (i < 3) leafAt(i) else null) ?: continue
        sb.append("w$w ")
    }
    return sb.toString()
}

// a component of the Opt form (P-348: `Segment?` alone is `rt.Opt[Segment]`) keeps the pair: its Go type is not the result's `*Segment`
value class Segment(val start: Int, val stop: Int)
fun segAt(i: Int): Pair<Segment?, Int> = (if (i > 0) Segment(0, i) else null) to i

fun optComponent(i: Int): Int {
    val (s, n) = segAt(i)
    var (t, m) = if (i > 1) segAt(i) else null to 0
    m += 1
    return (s?.stop ?: -1) + n + (t?.start ?: -5) + m
}

// the `.escape` pins: these shapes (`Long` components) are only destructured through the forms above, so no pair of them is made anywhere
fun span(i: Int): Pair<Long, Long> = i.toLong() to i.toLong() * 2
fun wide(i: Int): Pair<Long, Long> = i.toLong() * 3 to i.toLong() * 4
fun box3(i: Int): Triple<Long, Long, Long> = Triple(i.toLong(), 1L, 2L)
fun shortAt(i: Int): Pair<Long, Short>? = if (i > 1) i.toLong() to i.toShort() else null

fun destructureOnly(n: Int): Long {
    var total = 0L
    for (i in 0 until n) {
        var (a, b) = span(i)
        a++
        val (c, d) = if (i % 2 == 0) span(i) else wide(i)
        var (x, _, z) = when (i) {
            0 -> box3(i)
            1 -> Triple(1L, 2L, 3L)
            else -> box3(i + 1)
        }
        z += x
        var (s, t) = shortAt(i) ?: continue
        s += t
        total += a + b + c + d + x + z + s
    }
    return total
}

fun main() {
    println(varForm(7))
    println(varHoles(5))
    println(varElvis(listOf("a=1", "b", "=4", "cc=2")))
    println(ifCalls(true, 7))
    println(ifCalls(false, 7))
    for (n in listOf(-3, 0, 4, 5)) println(whenForms(n))
    println(whenThrows(1))
    println(whenThrows(2))
    try { whenThrows(3) } catch (e: IllegalArgumentException) { println(e.message) }
    println(varIf(true))
    println(varIf(false))
    println(nested(8, true))
    println(nested(8, false))
    println(nested(2, true))
    println(shadow(true))
    println(shadow(false))
    println(order())
    println(nullableIf(listOf("a=1", "b", "c=22"), true))
    println(nullableIf(listOf("1=a", "b", "22=c"), false))
    println(captured(true)())
    println(captured(false)())
    println(unused(true))
    println(inner(true, 5))
    println(inner(false, 5))
    println(outerName(true))
    println(outerName(false))
    println(kept(true, "k=3"))
    println(kept(true, "x"))
    println(kept(false, "x"))
    println(members(LeafOpener(), FixedOpener(), true, "ab"))
    println(members(LeafOpener(), FixedOpener(), false, "ab"))
    println(members(LeafOpener(), FixedOpener(), false, " "))
    println(members(LeafOpener(), FixedOpener(), false, "  "))
    println(okForms(listOf("a=1", "b", "ccc=3", "dd"), true))
    println(okForms(listOf("a=1", "b", "ccc=3", "dd"), false))
    println(optComponent(0))
    println(optComponent(3))
    println(destructureOnly(6))
    println(ticks)
}
