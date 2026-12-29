// P-801: a function type with context parameters is reported where it is written, not at the lambdas, calls and variables of that type.
class Log { fun add(s: String) = println(s) }

fun once(f: context(Log) () -> Unit) { f(Log()) }
val next: context(Log) (Int) -> Int = { it + 1 }
val mark: (context(Log, List<String>) String.(n: Int) -> Unit)? = null
val later: suspend context(Log) () -> Unit = { }
typealias Step = context(Log) (Int) -> Int
fun apply(s: Step, n: Int) = s(Log(), n)
inline fun <R> scope(l: Log, block: context(Log) () -> R): R = block(l)
fun nested(f: (context(Log) () -> Unit) -> Unit) = f { println("in") }
fun inner(f: context(Log) (context(Log) () -> Unit) -> Unit) = f(Log()) { println("in") }
class Holder(val run: context(Log) () -> Unit) { val same = run }
fun main() {
    once { println("a") }
    println(next(Log(), 1))
    with(Log()) { println(next(2)) }
    println(apply({ it * 2 }, 4))
    println(scope(Log()) { 3 })
    val steps = listOf<context(Log) () -> Unit>({ println("s") })
    steps.forEach { it(Log()) }
    Holder { println("h") }.same(Log())
}
