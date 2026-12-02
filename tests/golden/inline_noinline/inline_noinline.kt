var stored: () -> Unit = { }

fun store(f: () -> Unit) {
    stored = f
}

fun run2(f: () -> Unit) {
    f()
    f()
}

inline fun keep(a: () -> Unit, noinline b: () -> Unit) {
    a()
    store(b)
}

inline fun cross(crossinline c: () -> Unit) {
    run2 { c() }
}

inline fun direct(noinline n: () -> Unit) {
    n()
    n()
}

fun main() {
    keep({ println("a inlined") }) { println("b stored") }
    println("before")
    stored()
    cross { println("cross") }
    direct { println("direct") }
}
