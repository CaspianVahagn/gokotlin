// P-696: `Unit` filled in further up: a generic base class, an interface that fixes it, a stdlib `Iterator<Unit>`. The output is JVM Kotlin's.
interface Cmd<T> { fun exec(): T }
abstract class Mid<T> : Cmd<T> { fun twice() { exec(); exec() } }
class Leaf : Mid<Unit>() { override fun exec() { println("leaf") } }
interface Sub : Cmd<Unit>
class S : Sub { override fun exec() { println("s") } }
class It(var n: Int) : Iterator<Unit> { override fun hasNext() = n > 0; override fun next() { n--; println("next") } }
interface A<T> { fun get(i: Int): T; fun both(a: T, b: T): T }
class AU : A<Unit> { override fun get(i: Int) { println(i) }; override fun both(a: Unit, b: Unit) = a }
class K<X>(val x: X) : Cmd<Unit> { override fun exec() { println(x) } }
interface W<T> { fun w(f: () -> T = { error("no") }): Int }
class WU : W<Unit> { override fun w(f: () -> Unit): Int { f(); return 1 } }
fun <T> twice(c: Cmd<T>) { c.exec(); c.exec() }

fun main() {
    val m: Mid<Unit> = Leaf(); m.twice(); m.exec(); twice(m); Leaf().twice()
    val s: Sub = S(); s.exec(); twice(s)
    for (u in It(2)) println(u)
    val it: Iterator<Unit> = It(1); while (it.hasNext()) it.next()
    val a: A<Unit> = AU(); a.get(1); a.both(Unit, Unit); println(AU().both(Unit, Unit))
    twice(K(3))
    val w: W<Unit> = WU(); println(w.w { println("w") }); println(WU().w { println("w2") })
}
