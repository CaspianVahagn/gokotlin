class Box(val type: String, private val range: Int) {
    var size: Int = 1
    fun size(extra: Int) = size + extra
    fun scale(b: Box, p: Int) = b.range * p + range
    fun put(x: Int) = "int " + x
    fun put(x: String) = "string " + x
    internal fun tag() = type + "!"
    private fun secret() = range
    fun open() = secret()
}

class Item(var n: Int) {
    fun same(i: Item) = i.n == n
    fun bump(i: Int): Int {
        val it = n + i
        n = it
        return it
    }
}

private class Hidden(val v: Int) {
    fun twice() = v * 2
}

fun useHidden(): Int = Hidden(21).twice()

fun main() {
    val b = Box("crate", 3)
    println(b.type)
    println(b.size)
    println(b.size(4))
    println(b.scale(Box("x", 5), 2))
    println(b.put(1))
    println(b.put("a"))
    println(b.tag())
    println(b.open())
    val i = Item(1)
    println(i.same(Item(1)))
    println(i.bump(9))
    println(useHidden())
}
