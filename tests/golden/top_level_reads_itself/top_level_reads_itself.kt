// P-879: top-level properties whose initialisers lead back to themselves through functions, a table of functions, objects, classes, `toString` and `equals`: an `init()` sets them.
val before = "b" + g(2)

// by a function
val down: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }
fun again(n: Int): Int = down(n)
fun g(n: Int) = n * 2

// what reads the value at program start is set after it
val three = down(3)
val four = three + 1

// a Lazy that reads itself
val held: Lazy<Int> = lazy { if (down(1) > 5) held.value else 4 }
val text: String by lazy { if (down(0) > 0) viaText() else "text" }
fun viaText() = text + "!"

// a table of functions
val table: Map<String, (Int) -> Int> = mapOf("dec" to ::dec, "twice" to { it * 2 })
fun dec(n: Int): Int = if (n <= 0) table.size else table.getValue("dec")(n - 1)

// three properties in a ring
val a: (Int) -> String = { if (it <= 0) "a" else "a" + callB(it - 1) }
val b: (Int) -> String = { if (it <= 0) "b" else "b" + callC(it - 1) }
val c: (Int) -> String = { if (it <= 0) "c" else "c" + callA(it - 1) }
fun callA(n: Int) = a(n)
fun callB(n: Int) = b(n)
fun callC(n: Int) = c(n)

// an object and a class
val viaObject: (Int) -> Int = { if (it == 0) 0 else 1 + Counter.again(it - 1) }
object Counter {
    var calls = 0
    fun again(n: Int): Int { calls++; return viaObject(n) }
}
val viaClass: (Int) -> Int = { Step(it).again(it) }
class Step(val k: Int) {
    fun again(n: Int): Int = if (n == 0) k else viaClass(n - 1)
}

// toString and equals
val shown: (Int) -> Int = { if (it == 0) 0 else "${Shown(it - 1)}".length }
val same: (Int) -> Int = { if (it == 0) 0 else if (Shown(it - 1) == Shown(it - 1)) it else -1 }
class Shown(val n: Int) {
    override fun toString(): String = "K" + shown(n)
    override fun equals(other: Any?): Boolean = other is Shown && same(n) == other.n
    override fun hashCode() = n
}

// what holds such a function without calling it
class Config {
    companion object {
        val step = down
        val steps = listOf(down)
    }
}
object Holder { val step = down }
val viaConfig = Config.steps[0](2) + Config.step(1)

// a property that the cycle does not touch stays as it was
val plain = 7
val reader = { text + plain }

fun main() {
    println(before)
    println("${down(5)} $three $four ${held.value} $text")
    println("${table.size} ${dec(3)} ${table.getValue("twice")(4)}")
    println("${a(4)} ${b(1)} ${callC(2)}")
    println("${viaObject(4)} ${Counter.calls} ${viaClass(3)}")
    println("${shown(3)} ${same(3)}")
    println("${Holder.step(6)} $viaConfig ${reader()}")
}
