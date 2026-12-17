import kotlinx.coroutines.runBlocking

// P-349 (ADR-0055 phase 3): a function, member or interface method whose root declaration returns `Pair` / `Triple` (or a nullable one) has the Go
// results of the components; overrides and implementations follow the root. The Kotlin side is unchanged.

interface Node { fun name(): String }
class Paragraph(val text: String) : Node { override fun name() = "paragraph($text)"; override fun toString() = name() }
class Heading(val level: Int) : Node { override fun name() = "heading($level)"; override fun toString() = name() }
enum class State { Children, NoChildren }

// a top-level function: `func Split(s string, at int) (string, string)`, an expression body and a block body with several exits
fun split(s: String, at: Int): Pair<String, String> = s.substring(0, at) to s.substring(at)

fun classify(n: Int): Pair<String, Int> {
    if (n < 0) return Pair("negative", -n)
    return when {
        n == 0 -> "zero" to 0
        n % 2 == 0 -> "even" to n / 2
        else -> Pair("odd", n)
    }
}

// a pair that is not made in place is unpacked through a variable
fun echo(p: Pair<Int, Int>): Pair<Int, Int> {
    val q = if (p.first > p.second) p else Pair(p.second, p.first)
    return q
}

// `return g()` of a function with the same Go results passes them on
fun delegate(s: String): Pair<String, String> = split(s, 1)

// an interface method with two implementations; the nullable result has the niche `Node` (first non-null class or interface component):
// `Open(line string) (Node, State)`, null is `return nil, 0`
interface BlockParser {
    fun open(line: String): Pair<Node, State>?
    // a default method: the package function of its body has the same results
    fun openTrimmed(line: String): Pair<Node, State>? = open(line.trim())
}

class ParagraphParser : BlockParser {
    override fun open(line: String): Pair<Node, State>? = if (line.isEmpty()) null else Paragraph(line) to State.NoChildren
}

// a covariant override (non-null of a nullable root): the root's Go results, `return x, y` as for any value
class HeadingParser : BlockParser {
    override fun open(line: String): Pair<Node, State> {
        var level = 0
        while (level < line.length && line[level] == '#') level++
        return Pair(Heading(level), State.Children)
    }
}

// delegation: the members that `by` generates follow the root as well
class Tracing(private val inner: BlockParser) : BlockParser by inner

// no class or interface component: a trailing `ok bool`, null is `return "", 0, false`
fun keyValue(s: String): Pair<String, Int>? {
    val i = s.indexOf('=')
    if (i < 0) return null
    return s.substring(0, i) to s.substring(i + 1).length
}

// the niche is the first eligible component, here the second: `(int, Node)`, null is `return 0, nil`
fun nodeAt(nodes: List<Node>, i: Int): Pair<Int, Node>? = if (i >= 0 && i < nodes.size) i to nodes[i] else null

// Triple, and a nullable Triple with the niche in the middle
fun parts(s: String): Triple<Char, Int, String> = Triple(s[0], s.length, s.uppercase())

fun locate(nodes: List<Node>, name: String): Triple<Int, Node, String>? {
    for ((i, n) in nodes.withIndex()) if (n.name() == name) return Triple(i, n, "found")
    return null
}

// generic functions: `func Swap[A, B any](p *rt.Pair[A, B]) (B, A)`, a nullable one with type parameter components has the flag
fun <A, B> swap(p: Pair<A, B>): Pair<B, A> = p.second to p.first
fun <A, B> firstWith(xs: List<A>, b: B): Pair<A, B>? = if (xs.isEmpty()) null else xs[0] to b

// a member of a final class, of a generic class, of an object, of a value class and of an enum
class Cursor(var pos: Int) {
    fun advance(n: Int): Pair<Int, Int> { val old = pos; pos += n; return old to pos }
}

class Box<T>(val value: T) {
    fun twice(): Pair<T, T> = value to value
}

object Registry {
    fun lookup(key: String): Pair<Int, Node>? = if (key == "p") 1 to Paragraph("registered") else null
}

value class Span(val from: Int, val to: Int) {
    fun bounds(): Pair<Int, Int> = from to to
}

enum class Dir {
    Up, Down;
    fun delta(): Pair<Int, Int> = if (this == Up) 0 to -1 else 0 to 1
}

// an open class: the virtual call goes through `self`, an override calls `super`
open class Shape {
    open fun size(): Pair<Int, Int> = 1 to 1
    fun area(): Int { val (w, h) = size(); return w * h }
}

class Rect(val w: Int, val h: Int) : Shape() {
    override fun size(): Pair<Int, Int> { val (sw, sh) = super.size(); return w * sw to h * sh }
}

// a generic interface: the implementation's results are those of `Source<Int>`
interface Source<T> { fun next(): Pair<T, Boolean> }

class Countdown(var n: Int) : Source<Int> {
    override fun next(): Pair<Int, Boolean> { n--; return n to (n > 0) }
}

// a `try` expression: the closure stores the pair, the function returns its components
class Invalid(msg: String) : Exception(msg)
fun checked(n: Int): Int = if (n < 0) throw Invalid("negative $n") else n
fun safeHalf(n: Int): Pair<Int, String>? = try { checked(n) / 2 to "ok" } catch (e: Invalid) { null }

// `@Throws` (P-363): the body `parsePair` has the Go results, the wrapper `func ParsePair(s string) (string, int, error)`
@Throws(Invalid::class)
fun parsePair(s: String): Pair<String, Int> = if (s.isEmpty()) throw Invalid("empty") else s to s.length

// a suspend function: the context first, the same results
suspend fun fetch(id: Int): Pair<Int, String> = id to "item$id"

fun main() {
    val (head, tail) = split("gokotlin", 2)
    println("$head|$tail")
    for (n in listOf(-3, 0, 4, 7)) {
        val (kind, v) = classify(n)
        println("$kind $v")
    }
    println(echo(1 to 2))
    println(echo(5 to 3))
    println(delegate("xyz"))

    val parsers = listOf(ParagraphParser(), HeadingParser(), Tracing(ParagraphParser()))
    for (p in parsers) {
        for (line in listOf("## title", "", "  text  ")) {
            val (node, state) = p.openTrimmed(line) ?: continue
            println("${node.name()} $state")
        }
    }
    val (h, hs) = HeadingParser().open("###")
    println("${h.name()} $hs")

    println(keyValue("a=bc"))
    println(keyValue("abc"))
    val nodes = listOf<Node>(Paragraph("x"), Heading(2))
    println(nodeAt(nodes, 1)?.second?.name())
    println(nodeAt(nodes, 5))
    val (c, size, up) = parts("kotlin")
    println("$c $size $up")
    println(locate(nodes, "heading(2)"))
    println(locate(nodes, "none"))

    println(swap("a" to 1))
    println(firstWith(listOf(3, 4), "b"))
    println(firstWith(listOf<Int>(), "b"))

    val cursor = Cursor(10)
    val (from, to) = cursor.advance(5)
    println("$from -> $to (${cursor.pos})")
    println(Box("v").twice())
    println(Registry.lookup("p")?.second?.name())
    println(Registry.lookup("q"))
    println(Span(2, 9).bounds())
    println(Dir.Up.delta())
    println(Dir.Down.delta())

    println(Shape().area())
    println(Rect(3, 4).area())
    val src: Source<Int> = Countdown(2)
    while (true) {
        val (value, more) = src.next()
        println("next $value")
        if (!more) break
    }
    println(safeHalf(9))
    println(safeHalf(-1))
    val (word, count) = parsePair("go")
    println("$word $count")
    try { parsePair("") } catch (e: Invalid) { println("thrown ${e.message}") }
    runBlocking {
        val (id, item) = fetch(7)
        println("$id $item")
    }
}
