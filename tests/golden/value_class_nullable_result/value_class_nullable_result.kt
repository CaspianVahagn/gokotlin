// P-374 (ADR-0055 phase 2 follow-up): a function or interface method whose result is `X?` of a value class with several properties has the Go results
// `(X, bool)` instead of `rt.Opt[X]` (a 40-byte struct returned through memory and copied on every `Value()`): `return X{}, false` is null. A local that
// holds the result and is only tested and smart cast is `b, ok := r.Last()`; the other uses of the `X?` make the Opt of the call, `rt.MakeOpt(r.Last())`.
interface Node {
    fun kind(): Int
}

class Para(private val k: Int) : Node {
    override fun kind() = k
    override fun toString() = "Para($k)"
}

value class Block(val node: Node, val id: Int)

// an interface method and its implementations: the same Go results
interface Reg {
    fun last(): Block?

    // a default method: the package function of its body has them too
    fun lastId(): Int = last()?.id ?: -1
}

open class Ctx : Reg {
    private val blocks = ArrayList<Block>()

    fun push(b: Block) {
        blocks.add(b)
    }

    override fun last(): Block? {
        val l = blocks.size
        if (l != 0) return blocks[l - 1]
        return null
    }

    // an `if` expression: the `return` goes into its branches
    fun first(): Block? = if (blocks.isEmpty()) null else blocks[0]

    // an elvis between two calls with these results
    fun lastOrFirst(): Block? = last() ?: first()
}

// an override in a subclass, through `self`
class Skipping : Ctx() {
    override fun last(): Block? {
        val b = super.last()
        if (b != null && b.id < 0) return null
        return b
    }
}

// a top-level function, and one that passes the results on
fun find(xs: List<Block>, id: Int): Block? {
    for (b in xs) if (b.id == id) return b
    return null
}

fun again(xs: List<Block>, id: Int): Block? = find(xs, id)

// a `when` of several values
fun pick(xs: List<Block>, i: Int): Block? = when {
    i < 0 -> null
    i < xs.size -> xs[i]
    else -> find(xs, i)
}

// the uses: a null test and smart casts read the results directly
fun useLast(r: Reg): Int {
    val b = r.last()
    return if (b != null) b.id + b.node.kind() else 0
}

// only the test
fun hasLast(r: Reg): Boolean {
    val b = r.last()
    return b != null
}

fun idOrZero(r: Reg): Int = r.last()?.id ?: 0

fun nodeOf(r: Reg): Node? = r.last()?.node

fun mustLast(r: Reg): Block = r.last()!!

fun orDefault(r: Reg, d: Block): Block = r.last() ?: d

fun direct(r: Reg): Boolean = r.last() == null

// a local that goes on as the `X?`: the Opt of the call
fun keep(r: Reg): Block? {
    val b = r.last()
    println(b)
    return b
}

fun describe(b: Block?): String = if (b == null) "none" else "block ${b.id}"

// inside a `try`: the result temporary is the Opt, unpacked at the return
fun guarded(r: Reg, fail: Boolean): Block? = try {
    if (fail) throw IllegalStateException("fail")
    r.last()
} catch (e: IllegalStateException) {
    null
}

// widened: `Any?` and an interface the value class implements, null stays null
interface Sized { fun size(): Int }

value class Span(val from: Int, val to: Int) : Sized {
    override fun size() = to - from
}

fun spanAt(xs: List<Span>, i: Int): Span? = if (i < xs.size) xs[i] else null

fun widened(xs: List<Span>, i: Int): String {
    val s = spanAt(xs, i)
    val a: Any? = s
    val z: Sized? = s
    val n = if (s != null) s.size() else -1
    return "$a ${z?.size()} $n ${a == null}"
}

// more uses of a local that holds the results: `?.let`, a copy, a `when` subject, a template, `==`, a lambda, `!!`; a read in an object expression keeps the Opt
fun uses(r: Reg, other: Block?): String {
    val b = r.last()
    val viaLet = b?.let { it.id * 10 } ?: -10
    val copy = b
    val kind = when (b) {
        null -> "empty"
        else -> "at ${b.id}"
    }
    val same = b == other
    val later = { if (b != null) b.id else -1 }
    val forced = if (other != null) b!!.id else 0
    return "$viaLet $kind $same ${later()} $forced ${describe(copy)} $b"
}

// delegation: the member that `by` generates passes the results on
class Tracing(private val inner: Reg) : Reg by inner

// a default argument, an extension, a `when` subject, a lambda that returns the `X?`, another value class
fun findFrom(xs: List<Block>, id: Int = 20): Block? = find(xs, id)

fun Reg.lastNode(): Node? = last()?.node

fun subject(r: Reg): String = when (val b = r.last()) {
    null -> "no block"
    else -> "block ${b.id}"
}

fun lazyLast(r: Reg): () -> Block? = { r.last() }

value class Pos(val value: String, val line: Int)

fun at(xs: List<Pos>, line: Int): Pos? {
    for (p in xs) if (p.line == line) return p
    return null
}

interface Show { fun show(): String }

fun captured(r: Reg): String {
    val b = r.last()
    val s = object : Show {
        override fun show() = if (b != null) "obj ${b.id}" else "obj none"
    }
    return s.show()
}

fun main() {
    val c = Ctx()
    println(useLast(c))
    println(hasLast(c))
    println(idOrZero(c))
    println(nodeOf(c))
    println(c.lastId())
    println(direct(c))
    c.push(Block(Para(7), 1))
    c.push(Block(Para(8), 2))
    println(useLast(c))
    println(hasLast(c))
    println(idOrZero(c))
    println(nodeOf(c))
    println(c.lastId())
    println(direct(c))
    println(mustLast(c).id)
    println(orDefault(Ctx(), Block(Para(0), 9)).id)
    println(keep(c)?.id)
    println(describe(c.first()))
    println(describe(Ctx().lastOrFirst()))
    val xs = listOf(Block(Para(1), 10), Block(Para(2), 20))
    println(describe(find(xs, 20)))
    println(describe(again(xs, 30)))
    println(describe(pick(xs, -1)))
    println(describe(pick(xs, 1)))
    println(describe(pick(xs, 10)))
    println(describe(guarded(c, false)))
    println(describe(guarded(c, true)))
    val s = Skipping()
    s.push(Block(Para(3), -1))
    println(describe(s.last()))
    println(useLast(s))
    s.push(Block(Para(4), 4))
    println(describe(s.last()))
    // as a statement, and through a function value
    c.last()
    val f: (Reg) -> Block? = Reg::last
    println(describe(f(c)))
    val g: () -> Block? = s::last
    println(describe(g()))
    println(uses(c, Block(c.last()!!.node, 2)))
    println(uses(Ctx(), null))
    println(captured(c))
    println(captured(Ctx()))
    println(describe(Tracing(c).last()))
    println(Tracing(Ctx()).lastId())
    println(describe(findFrom(xs)))
    println(c.lastNode())
    println(subject(c))
    println(subject(Ctx()))
    println(describe(lazyLast(c)()))
    val ps = listOf(Pos("a", 1), Pos("b", 2))
    val p = at(ps, 2)
    if (p != null) println("${p.value}@${p.line}")
    println(at(ps, 3))
    println(widened(listOf(Span(1, 4)), 0))
    println(widened(listOf(Span(1, 4)), 1))
    try {
        mustLast(Ctx())
    } catch (e: NullPointerException) {
        println("npe")
    }
}
