// P-377: `is`, `as` and `as?` to an interface (or an open class, also a Go interface) are the type assertion of the site, `_, ok := x.(I)`, which Go caches per
// site; the inlined `rt.Is[I]` / `rt.As[I]` / `rt.AsOrNil[I]` asserted through the dictionary of the generic function (`runtime.assertE2I2`, the .escape pin).
// As a condition the assertion is the `if`'s own statement; as the value of a variable it declares the variable; anywhere else in a statement (an argument,
// a receiver, a return value) it is a statement right before, as long as nothing before it in the statement has an effect. A failed `as` is the same
// ClassCastException (NullPointerException for null) as `rt.As` throws.
interface Node {
    val id: Int
}

interface Inline : Node {
    fun width(): Int
}

open class Shape(val name: String)

class Text(override val id: Int, val s: String) : Node, Inline {
    override fun width(): Int = s.length
}

class Block(override val id: Int) : Node

class Sq(val side: Int) : Shape("sq")

class Holder(val node: Node, var any: Any?)

fun widthOf(i: Inline): Int = i.width()

fun label(prefix: String, w: Int): String = "$prefix$w"

// conditions
fun cond(n: Node): String {
    if (n is Inline) return "inline"
    return "block"
}

fun condNot(x: Any?): String {
    if (x !is Inline) return "not inline"
    return "inline ${x.width()}"
}

fun condProperty(h: Holder, limit: Int): String {
    if (h.any is Inline && limit > 0) return "inline any"
    return "other any"
}

fun condElseIf(x: Any): String {
    if (x is Shape) {
        return "shape ${x.name}"
    } else if (x is Inline) {
        return "inline ${x.width()}"
    } else {
        return "other"
    }
}

fun condCall(h: Holder): Boolean {
    if ((h.node as Inline).width() > 2) return true
    return false
}

// expressions
fun isValue(n: Node): Boolean = n is Inline

fun isNotValue(n: Any): Boolean {
    val b = n !is Shape
    return b
}

fun asValue(n: Node): Int {
    val i = n as Inline
    return i.width()
}

fun asOrNilValue(x: Any?): Int {
    val i = x as? Inline
    return i?.width() ?: -1
}

fun asReturn(x: Any): Inline = x as Inline

fun asOrNilReturn(x: Any?): Shape? = x as? Shape

fun asCallOperand(h: Holder): Int {
    val i = h.any as Inline
    return i.width()
}

// arguments and receivers
fun asArgument(n: Node): Int = widthOf(n as Inline)

fun isArgument(prefix: String, n: Node): String = label(prefix, if (n is Inline) 1 else 0) + " " + (n is Inline)

fun asReceiver(n: Node): Int = (n as Inline).width() + 1

fun asOrNilArgument(x: Any?): String = describe(x as? Inline)

fun describe(i: Inline?): String = if (i == null) "none" else "w=${i.width()}"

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
    val text = Text(1, "abc")
    val block = Block(2)
    val sq = Sq(3)
    report("cond") { cond(text) }
    report("cond miss") { cond(block) }
    report("cond not") { condNot(sq) }
    report("cond not null") { condNot(null) }
    report("cond not hit") { condNot(text) }
    report("cond property") { condProperty(Holder(block, text), 1) }
    report("cond property miss") { condProperty(Holder(block, sq), 1) }
    report("cond else if shape") { condElseIf(sq) }
    report("cond else if inline") { condElseIf(text) }
    report("cond else if other") { condElseIf("s") }
    report("cond call") { condCall(Holder(text, null)) }
    report("cond call fail") { condCall(Holder(block, null)) }
    report("is value") { isValue(text) }
    report("is value miss") { isValue(block) }
    report("is not value") { isNotValue(sq) }
    report("is not value hit") { isNotValue(text) }
    report("as value") { asValue(text) }
    report("as value fail") { asValue(block) }
    report("as? value") { asOrNilValue(text) }
    report("as? value miss") { asOrNilValue(sq) }
    report("as? value null") { asOrNilValue(null) }
    report("as return") { asReturn(text).width() }
    report("as return fail") { asReturn(5) }
    report("as? return") { asOrNilReturn(sq)?.name }
    report("as? return miss") { asOrNilReturn(text) }
    report("as call operand") { asCallOperand(Holder(block, text)) }
    report("as call operand null") { asCallOperand(Holder(block, null)) }
    report("as argument") { asArgument(text) }
    report("as argument fail") { asArgument(block) }
    report("is argument") { isArgument("p", text) }
    report("is argument miss") { isArgument("p", block) }
    report("as receiver") { asReceiver(text) }
    report("as receiver fail") { asReceiver(block) }
    report("as? argument") { asOrNilArgument(text) }
    report("as? argument miss") { asOrNilArgument(7) }
}
