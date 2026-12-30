// P-842: `?:` as an operand. The left side of most of them is known not to be null: the `?:` is decided at compile time, and its value is read from the box of the left side.
@JvmInline value class Id(val v: Int) {
    operator fun plus(o: Id) = Id(v + o.v)
}

enum class Col { RED, BLUE }

class Holder(val f: Int) {
    val g = (f.takeIf { it > 0 } ?: 42) + 1
    fun k(n: Int = (f.known() ?: 42) + 2) = n + 1
}

var log = ""
fun <T> say(n: String, v: T): T { log += n; return v }
inline fun <T : Any> T.known(): T? = this
inline fun orOne(x: Int?): Int = (x ?: 1) + 1
inline fun ordinalOr(c: Col?): Int = (c ?: Col.BLUE).ordinal + 1
inline fun valueOr(i: Id?): Int = (i ?: Id(1)).v + 1
fun half(x: Int) = (x.takeIf { it > 3 } ?: 42) / 2
fun two(a: Int, b: Int) = a * 100 + b
val top = (5.takeIf { it > 3 } ?: 42) + 10

fun places() {
    val x = 7
    val n = (x.takeIf { a -> a != 10 } ?: 42) + 10
    println("val $n")
    if ((x.takeIf { it > 3 } ?: 42) % 2 == 1) println("condition")
    if (5 < (x.takeIf { it > 3 } ?: 42) && (x.takeIf { it > 3 } ?: 42) == 7) println("comparison")
    if (true.takeIf { x > 3 } ?: false) println("the condition itself")
    val right = 10 - (x.takeIf { it > 3 } ?: 42)
    val both = (x.takeIf { it > 3 } ?: 42) * (x.takeIf { it > 30 } ?: 5)
    val minus = -(x.takeIf { it > 3 } ?: 42)
    println("right $right, both $both, minus $minus")
    println("template ${(x.takeIf { it > 3 } ?: 42) + 1} ${x.takeIf { it > 3 } ?: 42}")
    val xs = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)
    xs[0] += x.takeIf { it > 3 } ?: 42
    println("index ${xs[(x.takeIf { it > 3 } ?: 2) - 1]} ${xs[0]}")
    var sum = 1
    sum += (x.takeIf { it > 3 } ?: 42) - 1
    for (i in 1..3) sum += (i.known() ?: 42) * 2
    println("+= $sum")
    println("argument ${two(x.takeIf { it > 3 } ?: 42, (x.takeIf { it > 3 } ?: 42) + 1)}")
    println("compareTo ${(x.takeIf { it > 3 } ?: 42).compareTo(3)}")
    println("list ${listOf(x.takeIf { it > 3 } ?: 42, (x.takeIf { it > 3 } ?: 42) + 1)}")
    println("pair ${(x.takeIf { it > 3 } ?: 42) to 1.0}")
    val any: Any = x.takeIf { it > 3 } ?: "s"
    println("any $any ${any is Int}")
    val f = { (x.takeIf { it > 3 } ?: 42) + 1 }
    println("lambda ${f()}")
    println("body ${half(9)} ${half(1)}, top $top, property ${Holder(4).g}, default ${Holder(4).k()}")
    println("inline ${orOne(5)} ${orOne(x)} ${orOne(null)} ${ordinalOr(Col.RED)} ${valueOr(Id(3))}")
}

fun types() {
    val x = 7
    println("Long ${(5L.known() ?: 42L) + 10L}")
    println("Double ${(2.5.known() ?: 4.0) / 2.0}")
    println("Boolean ${!(true.known() ?: false)}")
    println("String ${("abc".known() ?: "zz") + "!"} ${("abc".known() ?: "zz").length}")
    println("Char ${('c'.known() ?: 'z') + 1}")
    val id = Id(4)
    println("value class ${(id.known() ?: Id(9)) + Id(1)} ${(id.known() ?: Id(9)).v + 1}")
    val col = Col.RED
    println("enum ${(col.known() ?: Col.BLUE).ordinal + 1}")
    println("chain ${(x.takeIf { it > 30 } ?: x.takeIf { it > 3 } ?: 42) + 10}")
    println("let ${(x.known()?.let { it + 1 } ?: 42) + 10}")
    println("run ${(run { if (x > 3) x else null } ?: 42) + 10}")
}

fun order() {
    log = ""
    val a = say("1", 5) + (say("2", 7).takeIf { it > say("3", 3) } ?: say("x", 42)) * say("4", 10)
    val b = (say("5", 7).takeIf { false } ?: say("6", 42)) - say("7", 2)
    println("$a $b $log")
    var v = 1
    val c = v.let { it.known() ?: 3 } + run { v = 5; v } + (v.known() ?: 2)
    println("$c")
}

fun main() {
    places()
    types()
    order()
}
