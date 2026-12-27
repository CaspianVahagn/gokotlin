// P-692: each part of a template or of a `+` chain is text before the next part runs, also when that one changes the list, map or object
class Counter(var n: Int) {
    override fun toString() = "C$n"
    fun up(): Int {
        n++
        return n
    }
}

data class Holder(val xs: MutableList<Int>, val name: String)

data class Point(val x: Int, val y: Int)

/** Its `toString` changes what a later part reads. */
class Loud(val log: MutableList<String>) {
    override fun toString(): String {
        log.add("text")
        return "L${log.size}"
    }
}

class Failing {
    override fun toString(): String = throw IllegalStateException("no text")
}

interface Shape

class Square(val sides: MutableList<Int>) : Shape {
    override fun toString() = "Square$sides"
}

class Box(var xs: MutableList<Int>?) {
    fun show() = println("${this.xs} ${xs?.add(1)} $xs")
}

fun grow(xs: MutableList<Int>): Int {
    xs.add(0)
    return xs.size
}

fun total(xs: List<Int>): Int {
    var sum = 0
    for (x in xs) sum += x
    return sum
}

fun collections() {
    val xs = mutableListOf(1)
    println("$xs ${xs.add(2)} $xs ${xs.removeAt(0)} $xs")
    println("" + xs + xs.add(3) + xs)
    val m = mutableMapOf(1 to 2)
    println("$m ${m.remove(1)} $m ${m.put(3, 4)} $m")
    val s = mutableSetOf(1)
    println("$s ${s.add(2)} ${s.remove(1)} $s")
    val sb = StringBuilder("q")
    println("$sb ${sb.append("x")} ${sb.append("y").length} $sb")
    println("$xs ${if (grow(xs) > 2) "many" else "few"} $xs")
    Box(xs).show()
    Box(null).show()
}

fun objects() {
    val xs = mutableListOf(1)
    val c = Counter(1)
    println("$c ${c.up()} $c ${xs.add(c.n)} $xs")
    println("$c ${xs.add(c.up())} $c")
    val h = Holder(xs, "h")
    println("$h ${xs.add(2)} $h")
    val any: Any = xs
    val shape: Shape = Square(xs)
    println("$any $shape ${xs.add(3)} $any $shape")
    val pair = xs to "p"
    println("$pair ${xs.removeAt(0)} $pair")
    val log = mutableListOf<String>()
    val loud = Loud(log)
    println("$loud ${log.size} $loud ${if (log.size > 1) "two" else "one"}")
    try {
        println("${Failing()} ${xs.add(9)}")
    } catch (e: IllegalStateException) {
        println("${e.message} $xs")
    }
}

/** Nothing here changes a text that stands in front: no temporary holds one. */
fun unchanged(xs: MutableList<Int>, ys: List<Int>, p: Point, c: Counter, long: Boolean) {
    println("$xs ${if (long) "long" else "short"} $c")
    println("$xs ${ys.map { it + 1 }} ${ys.sortedByDescending { it }} ${ys.joinToString("-") { "<$it>" }}")
    println("$c ${if (long) total(ys) else 0}")
    println("$p ${xs.add(5)}")
}

/** `format` makes its text at the end, from what the lists hold then. */
fun formatted(xs: MutableList<Int>) = println("%s %s %s".format(xs, xs.add(7), xs))

fun main() {
    collections()
    objects()
    unchanged(mutableListOf(1), listOf(1, 2), Point(1, 2), Counter(3), true)
    formatted(mutableListOf(1))
}
