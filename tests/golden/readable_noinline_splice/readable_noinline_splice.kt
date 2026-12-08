// P-138 (Q431): a noinline lambda that the inline function hands on once to another function is the func literal at that call, not a temporary:
// `Store(func() { ... })`, `Twice(func() int { ... })`. A lambda that is called (twice, or by name) stays a local.
var stored: () -> Unit = { }

fun store(f: () -> Unit) {
    stored = f
}

fun twice(f: () -> Int): Int = f() + f()

inline fun keep(a: () -> Unit, noinline b: () -> Unit) {
    a()
    store(b)
}

inline fun total(noinline f: () -> Int): Int = twice(f)

inline fun again(noinline n: () -> Unit) {
    n()
    n()
}

fun main() {
    keep({ println("keep: inline part") }) { println("keep: stored part") }
    println("before")
    stored()
    println(total { 21 })
    again { println("again") }
}
