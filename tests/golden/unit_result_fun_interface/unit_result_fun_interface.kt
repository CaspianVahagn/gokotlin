// P-662: a lambda or function value without a result as a fun interface whose method returns a type parameter.

fun interface Act<T> { fun run(): T }
fun interface Each<T, R> { fun on(x: T): R; fun twice(x: T): R { on(x); return on(x) } }
fun <T> go(a: Act<T>): T = a.run()
fun <T, R> each(x: T, e: Each<T, R>): R = e.twice(x)
fun f() { println("f") }
fun g(x: Int) { println("g$x") }
fun make(): () -> Unit { println("make"); return { println("made") } }
fun main() {
    go { println("sam") }
    val a: Act<Unit> = Act { println("b") }
    a.run(); println(a.run()); println(go(a))
    go(::f); go(make()); val v = { println("v") }; go(v)
    go { if (a == a) return@go; println("no") }
    println(each(3) { println(it) }); each(4, ::g)
    println(each("s") { it.length })
}
