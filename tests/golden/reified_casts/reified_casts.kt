class PingA(val n: Int)
class PingB

val hs = mutableListOf<(Any) -> String>()

inline fun <reified T> on(noinline f: (T) -> String) {
    hs.add { m -> if (m is T) f(m as T) else "" }
}

inline fun <reified T> on2(noinline f: (T?) -> String) {
    hs.add { m -> f(m as? T) }
}

inline fun <reified T> force(m: Any): T = m as T

fun identity(x: PingA): PingA = x as PingA

fun main() {
    on<PingA> { p -> "a" + p.n }
    on2<PingA> { p -> "b" + p?.n }
    hs.forEach { println(it(PingA(1))) }
    println(hs[1](PingB()))
    println(identity(PingA(7)).n)
    println(force<PingA>(PingA(3)).n)
    try {
        force<PingA>(PingB())
    } catch (e: ClassCastException) {
        println("cce")
    }
}
