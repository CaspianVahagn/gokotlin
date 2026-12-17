// P-370: `if (x is T && x.f ...) { ... x.g } else { ... }` binds the asserted value once, as `if t, ok := x.(*T); ok && ... { } else { }`, like the same
// condition without an else. The else side is generated once, and no `x.(T)` repeats in the condition or the body.
interface Node {
    val id: Int
}

class Text(override val id: Int, var start: Int, var stop: Int) : Node {
    fun soft(): Boolean = start < 0
}

class Block(override val id: Int) : Node

class Holder(val last: Node?) {
    val items = mutableListOf<Node>()
}

fun mergeAppend(last: Node?, items: MutableList<Node>, start: Int, stop: Int) {
    if (last is Text && last.start == start && !last.soft()) {
        last.stop = stop
    } else {
        items.add(Text(items.size, start, stop))
    }
}

fun classify(n: Node, limit: Int): String {
    if (limit > 0 && n is Text && n.stop > limit) {
        return "long text ${n.id} ${n.stop}"
    } else if (n is Block && !(n.id < 0)) {
        return "block ${n.id}"
    } else {
        return "other ${n.id}"
    }
}

fun viaProperty(h: Holder, start: Int): String {
    val last = h.last
    return if (last is Text && last.start == start) "same ${last.stop}" else "new"
}

// a stable property of another object: bound once like a local (P-378), `if _t1, _t2 := h.Last.(*Text); _t2`
fun viaReceiver(h: Holder, start: Int): String {
    if (h.last is Text && h.last.start == start && !h.last.soft()) {
        return "same ${h.last.stop}"
    } else {
        return "new"
    }
}

fun main() {
    val items = mutableListOf<Node>()
    val t = Text(1, 5, 7)
    mergeAppend(t, items, 5, 9)
    println("${t.stop} ${items.size}")
    mergeAppend(t, items, 6, 9)
    println("${t.stop} ${items.size}")
    mergeAppend(null, items, 1, 2)
    println(items.size)
    mergeAppend(Block(3), items, 1, 2)
    println(items.size)
    println(classify(Text(1, 0, 10), 5))
    println(classify(Text(2, 0, 3), 5))
    println(classify(Block(4), 5))
    println(classify(Block(-4), 5))
    println(classify(Text(1, 0, 10), 0))
    println(viaProperty(Holder(t), 5))
    println(viaProperty(Holder(t), 6))
    println(viaProperty(Holder(null), 6))
    println(viaReceiver(Holder(t), 5))
    println(viaReceiver(Holder(t), 6))
}
