// P-377: an interface assertion moves into a statement before its use only where Kotlin's order stays: nothing the statement evaluates before it has an
// effect, or it is a test / `as?` of a `val` or parameter (no effect, cannot throw). A cast after a call keeps `rt.As` in its place, so the call runs first
// and its output comes before the ClassCastException; casts nested in each other move inner first; a `var` read after a call is not moved.
interface Node {
    val id: Int
}

interface Inline : Node {
    fun width(): Int
    fun next(): Any?
}

class Text(override val id: Int, val s: String, val nxt: Any?) : Inline {
    override fun width(): Int = s.length
    override fun next(): Any? = nxt
}

class Block(override val id: Int) : Node

fun log(s: String): Int {
    println("log $s")
    return s.length
}

fun pair(a: Int, b: Inline): String = "$a/${b.width()}"

fun pairIs(a: Int, b: Boolean): String = "$a/$b"

// the call runs first: the cast stays where it is
fun castAfterCall(n: Node): String = pair(log("first"), n as Inline)

// the cast comes first: it moves, and fails before the call
fun castBeforeCall(n: Node): String = pairIs((n as Inline).width(), log("second") > 0)

// a test of a parameter after a call moves: it has no effect
fun testAfterCall(n: Node): String = pairIs(log("third"), n is Inline)

// a `var` may change in the call: its test stays after it
fun varAfterCall(start: Node): String {
    var cur: Any = start
    return pairIs(log("fourth").also { cur = Block(0) }, cur is Inline)
}

// nested: the inner cast first
fun nested(n: Node): Int = ((n as Inline).next() as Inline).width()

// `&&`: a later operand of a `val` moves (evaluating it once more has no effect), the `&&` stays
fun lazyAnd(flag: Boolean, n: Node): Boolean = flag && n is Inline

// a test in a lambda is the lambda's own statement
fun inLambda(xs: List<Any>): Int = xs.count { it is Inline }

// an elvis over `as?`
fun elvis(x: Any?): Int = (x as? Inline)?.width() ?: -1

// a `while` condition stays `rt.Is`
fun walk(start: Any?): Int {
    var cur = start
    var n = 0
    while (cur is Inline) {
        n++
        cur = cur.next()
    }
    return n
}

// a cast in an `else if` condition stays `rt.As`
fun elseIfCast(n: Node, flag: Boolean): String {
    if (flag) {
        return "flag"
    } else if ((n as Inline).width() > 2) {
        return "wide"
    }
    return "narrow"
}

// unrelated interfaces: the assertion of the site since P-384 (no Go method of the same name in both)
interface Other

fun unrelated(n: Node): Boolean = n is Other

val top: Any = Text(9, "top", null)

// a top-level property keeps one expression
val topInline = top as Inline

fun report(label: String, f: () -> Any?) {
    try {
        println("$label: ${f()}")
    } catch (e: ClassCastException) {
        println("$label: ClassCastException ${e.message}")
    } catch (e: NullPointerException) {
        println("$label: NullPointerException ${e.message}")
    }
}

fun main() {
    val chain = Text(1, "ab", Text(2, "cde", null))
    val block = Block(3)
    report("cast after call") { castAfterCall(chain) }
    report("cast after call fail") { castAfterCall(block) }
    report("cast before call") { castBeforeCall(chain) }
    report("cast before call fail") { castBeforeCall(block) }
    report("test after call") { testAfterCall(chain) }
    report("var after call") { varAfterCall(chain) }
    report("nested") { nested(chain) }
    report("nested fail") { nested(Text(4, "x", block)) }
    report("nested null") { nested(Text(5, "x", null)) }
    report("lazy and") { lazyAnd(true, chain) }
    report("lazy and false") { lazyAnd(false, chain) }
    report("lambda") { inLambda(listOf(chain, block, "s", chain)) }
    report("elvis") { elvis(chain) }
    report("elvis miss") { elvis(block) }
    report("walk") { walk(chain) }
    report("else if") { elseIfCast(chain, false) }
    report("else if fail") { elseIfCast(block, false) }
    report("else if flag") { elseIfCast(block, true) }
    report("unrelated") { unrelated(block) }
    report("top") { topInline.width() }
}
