// P-543: the size of a collection, a length, an element or a key test beside a call that changes the collection is the one before the call.
class Box(val items: MutableList<Int>, val m: MutableMap<String, Int>, val s: MutableSet<Int>, val sb: StringBuilder) {
    fun grow(): Int { items.add(7); m["k" + m.size] = 1; s.add(s.size); sb.append("xy"); return 100 }
}
fun box() = Box(mutableListOf(1), mutableMapOf(), mutableSetOf(), StringBuilder())
fun size(): Int { val xs = mutableListOf(1); val f = { xs.add(2); 10 }; return xs.size + f() }
fun sizeField(b: Box): Int = b.items.size + b.grow()
fun mapSize(b: Box): Int = b.m.size + b.grow()
fun setSize(b: Box): Int = b.s.size + b.grow()
fun textLength(b: Box): Int = b.sb.length + b.grow()
fun empty(b: Box): Boolean = b.m.isEmpty() == (b.grow() == 100)
fun notEmpty(b: Box): Boolean = b.m.isNotEmpty() || b.grow() == 100 && b.m.isNotEmpty()
fun lastIndex(b: Box): Int = b.items.lastIndex * 1000 + b.grow()
fun has(b: Box): Boolean = ("k0" in b.m) == (b.grow() == 100)
fun hasInSet(b: Box): Boolean = (0 in b.s) == (b.grow() == 100)
fun args(a: Int, b: Int, c: Int): String = "$a $b $c"
fun passed(b: Box): String = args(b.items.size, b.grow(), b.items.size)
fun elements(b: Box): String = listOf(b.items.size, b.grow(), b.items.size).toString()
fun template(b: Box): String = "${b.items.size} ${b.grow()} ${b.items.size}"
fun index(b: Box): String { b.items[b.items.size - 1] = b.grow(); return b.items.toString() }
fun indexLocal(): String { val xs = mutableListOf(1, 2, 3); val f = { xs.add(9); xs.size }; xs[xs.size - 1] = f(); return "$xs" }
fun indexVar(): String { val xs = mutableListOf(1, 2, 3); var i = 0; val f = { i++; xs.add(9); xs.size }; xs[i] = f(); return "$xs" }
fun mapKey(b: Box): String { b.m["n" + b.m.size] = b.grow(); return b.m.keys.sorted().toString() }
fun compared(b: Box): Boolean = b.items.size < b.grow() - 98
fun first(b: Box): Int = b.items.first() + b.grow()
fun last(b: Box): Int = b.items.last() + b.grow()
fun arrays(): Int { val a = intArrayOf(1, 2); val f = { a[0] = 50; 10 }; return a.size + a[0] + f() }
fun joined(b: Box): String = b.items.joinToString("-") + b.grow()
fun text(b: Box): String = b.sb.toString() + b.grow() + b.sb
fun main() {
    println(size()); println(sizeField(box())); println(mapSize(box())); println(setSize(box())); println(textLength(box())); println(empty(box()))
    println(notEmpty(box())); println(lastIndex(box())); println(has(box())); println(hasInSet(box())); println(passed(box())); println(elements(box()))
    println(template(box())); println(index(box())); println(indexLocal()); println(indexVar()); println(mapKey(box())); println(compared(box()))
    println(first(box())); println(last(box())); println(arrays()); println(joined(box())); println(text(box()))
}
