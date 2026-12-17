// P-349: the call sites of functions with Go results for a `Pair` / `Triple` (ADR-0055 phase 3). A destructuring reads the results directly
// (`a, b := f()`), a use that keeps the pair makes it at the call (`rt.MakePair(f())`, nullable `rt.MakePairNil1` / `rt.MakePairOk`).

interface Node { fun name(): String }
class Leaf(val label: String) : Node { override fun name() = "leaf $label"; override fun toString() = name() }

interface Opener { fun open(line: String): Pair<Node, Int>? }
class LeafOpener : Opener {
    override fun open(line: String): Pair<Node, Int>? = if (line.isBlank()) null else Leaf(line) to line.length
}
class FixedOpener : Opener {
    override fun open(line: String): Pair<Node, Int> = Leaf("fixed") to 0
}

// the order of evaluation: the components are evaluated as Kotlin evaluates the arguments of `Pair(...)`
var ticks = 0
fun tick(): Int { ticks++; return ticks }
fun ticked(): Pair<Int, Int> = Pair(tick(), tick())
fun tickedTriple(): Triple<Int, Int, Int> = Triple(tick(), tick(), tick())

fun entry(s: String): Pair<String, Int>? = if ('=' in s) s.substringBefore('=') to s.substringAfter('=').toInt() else null
fun nodeOf(i: Int): Pair<Int, Node>? = if (i > 0) i to Leaf("n$i") else null

fun show(p: Pair<Int, Int>) = println("show $p")
fun showNullable(p: Pair<String, Int>?) = println("nullable $p")

// `?: continue`, `?: break`, `?: return`, `?: throw`: the test of the flag or of the niche right after the call
fun sum(lines: List<String>): Int {
    var total = 0
    for (l in lines) {
        val (k, v) = entry(l) ?: continue
        if (k == "stop") break
        total += v
    }
    for (l in lines) {
        val (_, v) = entry(l) ?: break
        total += v
    }
    return total
}

fun firstName(o: Opener, line: String): String {
    val (node, _) = o.open(line) ?: return "none"
    return node.name()
}

fun lengthOf(o: Opener, line: String): Int {
    // the niche is not declared: a temporary holds it for the test
    val (_, size) = o.open(line) ?: throw IllegalArgumentException("blank line")
    return size
}

fun niche2(i: Int): String {
    val (n, node) = nodeOf(i) ?: return "no node"
    return "$n ${node.name()}"
}

// `return g()` where the results differ (non-null into the `ok` form): through the pair
fun maybeTicked(b: Boolean): Pair<Int, Int>? = if (b) ticked() else null

// the `.escape` pins: these shapes (`Long` components) are only destructured, so no pair of them is made anywhere
fun span(i: Int): Pair<Long, Long> = i.toLong() to i.toLong() * 2
fun box3(i: Int): Triple<Long, Long, Long> = Triple(i.toLong(), 1L, 2L)
fun leafAt(i: Int): Pair<Node, Long>? = if (i % 2 == 0) Leaf("even $i") to i.toLong() else null
fun shortAt(i: Int): Pair<Long, Short>? = if (i > 1) i.toLong() to i.toShort() else null

fun destructureOnly(n: Int): Long {
    var total = 0L
    for (i in 0 until n) {
        val (a, b) = span(i)
        val (x, _, z) = box3(i)
        total += a + b + x + z
        val (leaf, w) = leafAt(i) ?: continue
        val (s, t) = shortAt(i) ?: continue
        total += w + s + t + leaf.name().length
    }
    return total
}

fun main() {
    println(destructureOnly(5))
    // destructuring: all, `_`, a Triple
    val (a, b) = ticked()
    println("$a $b")
    val (_, second) = ticked()
    println(second)
    val (x, _, z) = tickedTriple()
    println("$x $z")
    // a call as a statement: the results are dropped, no pair is made
    ticked()
    // component reads
    println(ticked().first)
    println(ticked().second)
    println(tickedTriple().third)
    println(entry("k=4")?.second)
    println(entry("k")?.first)
    // a call that keeps the pair: a variable, an argument, a collection element, `==`, a template, hashCode
    val kept = ticked()
    println(kept)
    show(ticked())
    showNullable(entry("q=2"))
    showNullable(entry("q"))
    println(listOf(ticked(), ticked()))
    println(ticked() == Pair(23, 24))
    println("template ${ticked()} ${entry("n=1")}")
    println(ticked().hashCode() == Pair(27, 28).hashCode())
    // a nullable result kept: made only when non-null
    val e = entry("v=9")
    if (e != null) println(e.first + e.second)
    when (val r = entry("w")) {
        null -> println("no entry")
        else -> println(r)
    }
    val (k1, v1) = entry("z=5")!!
    println("$k1 $v1")
    // the elvis forms
    println(sum(listOf("a=1", "b", "c=2", "stop=0", "d=4")))
    println(sum(listOf("a=1", "b=2")))
    println(firstName(LeafOpener(), "root"))
    println(firstName(LeafOpener(), " "))
    println(lengthOf(LeafOpener(), "abc"))
    try { lengthOf(LeafOpener(), "") } catch (ex: IllegalArgumentException) { println(ex.message) }
    println(niche2(3))
    println(niche2(0))
    // a call through the class whose override is non-null: the root's results, the test is not needed
    val (fixed, flen) = FixedOpener().open("ignored")
    println("${fixed.name()} $flen")
    println(maybeTicked(true))
    println(maybeTicked(false))
    // function references: an adapter makes the pair of the function type
    val ref = ::ticked
    println(ref())
    val opener = LeafOpener()
    val bound = opener::open
    println(bound("bound")?.second)
    val unbound = Opener::open
    println(unbound(FixedOpener(), "u"))
    println(listOf("a=1", "b").map(::entry))
    println(ticks)
}
