// P-484: an argument outside the contract of a stdlib function throws what JVM Kotlin throws, with its message. The .out file is the output of JVM
// Kotlin. A computed argument gets one check (rt/args.go), a constant inside the contract gets none.

fun num(x: Int) = x
fun txt(x: String) = x
fun three(): List<Int> = listOf(1, 2, 3)

inline fun attempt(label: String, block: () -> Any?) {
    try {
        println(label + " = " + block())
    } catch (e: NumberFormatException) {
        println(label + " ! NumberFormatException " + e.message)
    } catch (e: IllegalArgumentException) {
        println(label + " ! IllegalArgumentException " + e.message)
    } catch (e: IndexOutOfBoundsException) {
        println(label + " ! IndexOutOfBoundsException")
    }
}

fun counts(n: Int) {
    attempt("take") { three().take(n) }
    attempt("drop") { three().drop(n) }
    attempt("takeLast") { three().takeLast(n) }
    attempt("dropLast") { three().dropLast(n) }
    attempt("array take") { intArrayOf(1, 2, 3).take(n) }
    attempt("array takeLast") { intArrayOf(1, 2, 3).takeLast(n) }
    attempt("array dropLast") { arrayOf("a", "b").dropLast(n) }
    attempt("string take") { txt("abc").take(n) }
    attempt("string drop") { txt("abc").drop(n) }
    attempt("string takeLast") { txt("abc").takeLast(n) }
    attempt("string dropLast") { txt("abc").dropLast(n) }
    attempt("fused take") { three().map { it * 2 }.take(n) }
    attempt("fused filter take") { three().filter { it > 1 }.take(n).map { it + 1 } }
    attempt("chunked") { three().chunked(n) }
    attempt("windowed") { three().windowed(n) }
}

fun sizes(n: Int) {
    attempt("repeat") { txt("ab").repeat(n) }
    attempt("padStart") { txt("ab").padStart(n) }
    attempt("padEnd") { txt("ab").padEnd(n, '.') }
    attempt("List") { List(n) { it } }
    attempt("MutableList") { MutableList(n) { it } }
    attempt("ArrayList") { ArrayList<Int>(n) }
    attempt("HashSet") { HashSet<Int>(n) }
    attempt("HashMap") { HashMap<Int, Int>(n) }
}

fun bounds(from: Int, to: Int) {
    println("bounds $from $to")
    attempt("subList") { three().subList(from, to) }
    attempt("copyOfRange") { intArrayOf(1, 2, 3).copyOfRange(from, to).toList() }
    attempt("fill") {
        val a = intArrayOf(1, 2, 3)
        a.fill(9, from, to)
        a.toList()
    }
    attempt("decodeToString") { txt("abc").encodeToByteArray().decodeToString(from, to) }
    attempt("substring") { txt("abc").substring(from, to) }
}

fun constants() {
    println("constants")
    attempt("take") { three().take(-1) }
    attempt("take ok") { three().take(2) }
    attempt("string drop") { "ab".drop(-1) }
    attempt("takeLast ok") { "ab".takeLast(5) }
    attempt("chunked") { three().chunked(0) }
    attempt("chunked ok") { three().chunked(2) }
    attempt("repeat") { "ab".repeat(-1) }
    attempt("subList") { three().subList(2, 1) }
    attempt("copyOfRange") { arrayOf(1, 2).copyOfRange(2, 1).toList() }
    attempt("fill") {
        val a = intArrayOf(1, 2)
        a.fill(0, 2, 1)
        a.toList()
    }
    attempt("fill all") {
        val a = intArrayOf(1, 2)
        a.fill(5)
        a.toList()
    }
    attempt("getOrNull") { listOf(1, 2).getOrNull(-1) }
    println(listOf(1).getOrNull(-1))
}

fun parse(s: String) {
    println("[" + s + "] " + s.toDoubleOrNull() + " " + s.toFloatOrNull())
}

// The check runs after the receiver and all arguments are evaluated, and before anything the function does.
class Trace {
    var log = ""
    fun <T> saw(name: String, value: T): T {
        log += name + " "
        return value
    }
}

fun order() {
    val t = Trace()
    attempt("repeat") { t.saw("receiver", "ab").repeat(t.saw("n", -1)) }
    attempt("subList") { t.saw("receiver", three()).subList(t.saw("from", 2), t.saw("to", 1)) }
    attempt("copyOfRange") { t.saw("receiver", arrayOf(1, 2)).copyOfRange(t.saw("from", 2), t.saw("to", 1)).toList() }
    attempt("take") { t.saw("receiver", three()).take(t.saw("n", -1)) }
    attempt("string take") { t.saw("receiver", "ab").take(t.saw("n", -1)) }
    attempt("fill") {
        val a = intArrayOf(1, 2)
        a.fill(t.saw("x", 7), t.saw("from", 0), t.saw("to", 3))
        a.toList()
    }
    println(t.log)
    var from = 1
    attempt("changed") { three().subList(from, t.saw("to", ++from)) }
}

fun main() {
    for (n in listOf(-1, 0, 1, 4)) {
        println("n $n")
        counts(num(n))
    }
    for (n in listOf(-1, 3)) {
        println("n $n")
        sizes(num(n))
    }
    bounds(num(2), num(1))
    bounds(num(-1), num(2))
    bounds(num(0), num(4))
    bounds(num(1), num(3))
    constants()
    order()
    for (s in listOf("inf", "Infinity", "-NaN", "nan", " 1.5 ", "1.5f", "2D", "1_0", "0x1p3", "0x1", ".5", "5.", "1e999", "1dd")) parse(s)
    attempt("toDouble") { txt("inf").toDouble() }
}
