// P-476 (Q1172): a pointer to a local (`ptr(x)`, a pointer-receiver method of a Go value) may change it in any later call, so the local is read where Kotlin reads it.
// The receiver of such a method is its address, not its value: it is never copied.
import go.fmt.sscan
import go.log.slog.Level
import go.log.slog.LevelInfo

inline fun <T> late(x: T, block: () -> Unit): T {
    block()
    return x
}

inline fun <T> addr(x: T): Ptr<T> = ptr(x)

fun f(p: Any, q: Any, r: Any): String = "$p/$q/$r"
fun withDefault(p: Int, q: Int, r: Int = q + q): String = "$p/$q/$r"
fun write(p: Ptr<Int>, text: String): Int = sscan(text, p)

// an argument of an inline function that its lambda changes through a pointer
fun inlined(parameter: Int) {
    var n = 1
    println("var ${late(n) { sscan("42", ptr(n)) }} $n")
    val v = 1
    println("val ${late(v) { sscan("43", ptr(v)) }} $v")
    println("parameter ${late(parameter) { sscan("44", ptr(parameter)) }} $parameter")
    println("through addr ${late(n) { sscan("45", addr(n)) }} $n")
    println("nested ${late(late(n) { sscan("46", ptr(n)) }) { sscan("47", ptr(n)) }} $n")
    println("expression ${late(n + v) { sscan("48", ptr(n)) }} $n")
    val held = ptr(v)
    println("held ${late(v) { held.set(49) }} $v")
    val kept = n.let { sscan("50", ptr(n)); it }
    println("let $kept $n")
}

// the same in the operands of a call
fun operands() {
    var n = 1
    println(f(n, sscan("42", ptr(n)), n))
    val v = 1
    println(f(v, write(ptr(v), "43"), v))
    println(listOf(v, write(ptr(v), "44"), v))
    println("$v ${write(ptr(v), "45")} $v")
    println(v + write(ptr(v), "46") * 100 + v * 10000)
    println(v < write(ptr(v), "1") + 40)
    println(withDefault(n, write(ptr(n), "5")))
    n += write(ptr(n), "7")
    println(n)
    val copy = n
    write(ptr(n), "8")
    println("$copy $n")
    for (i in v..write(ptr(v), "3") + 1) print("$i ")
    println(v)
}

// nothing between the uses of the key can write it: `getOrPut` reads the variable itself, no copy
fun quiet(m: MutableMap<Int, MutableList<String>>) {
    var id = 0
    sscan("7", ptr(id))
    m.getOrPut(id) { mutableListOf() }.add("a")
    m.getOrPut(id) { mutableListOf() }.add("b")
    println(m)
}

class Config {
    var level: Level = LevelInfo
    var reads = 0

    fun text(s: String): ByteArray {
        reads++
        return s.toByteArray()
    }

    fun self(): Config {
        reads++
        return this
    }
}

fun debug(c: Config): Int {
    c.level.unmarshalText(c.text("DEBUG"))
    return c.reads
}

// methods with a pointer receiver: the variable or the field itself is changed, whatever the arguments need
fun receivers(loud: Boolean) {
    var l: Level = LevelInfo
    println("late ${late(l) { l.unmarshalText("ERROR".toByteArray()) }} $l")
    val v: Level = LevelInfo
    println("val ${late(v) { v.unmarshalText("ERROR".toByteArray()) }} $v")
    l.unmarshalText(if (loud) "WARN".toByteArray() else "INFO".toByteArray())
    println("branch $l")
    val reset = {
        l = LevelInfo
        "ERROR+1".toByteArray()
    }
    l.unmarshalText(reset())
    println("captured $l")
    val c = Config()
    c.level.unmarshalText(c.text("WARN"))
    println("field ${c.level} ${c.reads}")
    c.level.unmarshalText(if (loud) c.text("ERROR") else c.text("INFO"))
    println("field, branch ${c.level} ${c.reads}")
    c.self().level.unmarshalText(if (loud) c.text("INFO") else c.text("WARN"))
    println("field of a call ${c.level} ${c.reads}")
    println(f(c.level, debug(c), c.level))
}

fun main() {
    inlined(1)
    operands()
    quiet(mutableMapOf())
    receivers(true)
}
