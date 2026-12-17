// P-378: a smart cast of a stable `val` property of another object (`h.last`, a final class, no custom getter, read from a `val`, a parameter or `this`) binds the
// asserted value once, as a local `val` does (P-370): `if _t1, _t2 := h.Last.(*Text); _t2 && _t1.Start == s`, no `rt.Is` followed by `h.Last.(*Text)` in one
// condition. Also without an else, with an else-if, and in `when (h.last) { is Text -> }`. A property Kotlin does not smart-cast (a `var`, an open property)
// keeps the explicit cast that the source needs.
interface Node {
    val id: Int
}

class Text(override val id: Int, var start: Int, var stop: Int) : Node {
    fun soft(): Boolean = start < 0
}

class Block(override val id: Int) : Node

class Holder(val last: Node?, var current: Node?) {
    fun lastStart(): Int {
        if (last is Text && last.start > 0) return last.start
        return -1
    }
}

open class Base(open val node: Node?)

class Derived(node: Node?) : Base(node)

fun merge(h: Holder, start: Int, stop: Int): String {
    if (h.last is Text && h.last.start == start && !h.last.soft()) {
        h.last.stop = stop
        return "merged ${h.last.id}"
    } else {
        return "appended"
    }
}

fun withElse(h: Holder, start: Int): String {
    val r: String
    if (h.last is Text && h.last.start == start) {
        r = "same ${h.last.stop}"
    } else {
        r = "new"
    }
    return r
}

fun noElse(h: Holder): Int {
    var n = 0
    if (h.last is Text && h.last.stop > 0) {
        n = h.last.stop - h.last.start
    }
    return n
}

fun elseIf(h: Holder): String {
    if (h.last is Text && h.last.start > 0) {
        return "text ${h.last.start}"
    } else if (h.last is Block && h.last.id > 0) {
        return "block ${h.last.id}"
    }
    return "none"
}

fun viaWhen(h: Holder): String = when (h.last) {
    is Text -> "text ${h.last.start}-${h.last.stop}"
    is Block -> "block ${h.last.id}"
    else -> "null"
}

// negative: a `var` property is not smart-cast, the source casts it again
fun varProperty(h: Holder): Int {
    if (h.current is Text && (h.current as Text).start > 0) return (h.current as Text).start
    return -1
}

// negative: an open property is not smart-cast either
fun openProperty(b: Base): Int {
    if (b.node is Text && (b.node as Text).start > 0) return (b.node as Text).start
    return -1
}

fun main() {
    val t = Text(1, 5, 7)
    val h = Holder(t, Block(9))
    println(merge(h, 5, 9))
    println(t.stop)
    println(merge(h, 6, 10))
    println(merge(Holder(null, null), 1, 2))
    println(withElse(h, 5))
    println(withElse(h, 6))
    println(noElse(h))
    println(noElse(Holder(Block(2), null)))
    println(elseIf(h))
    println(elseIf(Holder(Block(4), null)))
    println(elseIf(Holder(Block(-4), null)))
    println(viaWhen(h))
    println(viaWhen(Holder(Block(3), null)))
    println(viaWhen(Holder(null, null)))
    println(h.lastStart())
    println(varProperty(Holder(null, Text(2, 3, 4))))
    println(varProperty(h))
    println(openProperty(Derived(Text(3, 8, 9))))
    println(openProperty(Derived(null)))
}
