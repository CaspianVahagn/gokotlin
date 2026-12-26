// P-620: the containers of `S : T` that are not converted: a copy would be seen through the other name, or there is none to make.
open class Sh(val n: String)
class Sq(n: String) : Sh(n)
class Out<out A>(val a: A)
interface Box<out A> { val a: A }
class B<A>(override val a: A) : Box<A>

fun <T, S : T> map(m: Map<String, S>): Map<String, T> = m
fun <T, S : T> nullableMap(m: Map<String, S>?): Map<String, T>? = m
fun <T, S : T> linked(m: LinkedHashMap<String, S>): LinkedHashMap<String, out T> = m
fun <T, S : T> set(m: Set<S>): Set<T> = m
fun <T, S : T> array(m: Array<S>): Array<out T> = m
fun <T, S : T> mutable(m: MutableList<S>): MutableList<out T> = m
fun <T, S : T> lists(m: List<List<S>>): List<List<T>> = m
fun <T, S : T> maps(m: List<Map<String, S>>): List<Map<String, T>> = m
fun <T, S : T> outs(m: Out<S>): Out<T> = m
fun <T, S : T> boxes(m: Box<S>): Box<T> = m
fun <T, S : T> boxOrNull(m: B<S>?): Box<T>? = m
fun <T, S : T> pair(p: Pair<List<S>, Int>): Pair<List<T>, Int> = p
fun <T, S : T> function(f: () -> Map<String, S>): () -> Map<String, T> = f

class Holder<T, S : T>(src: Map<String, S>) {
    val wide: Map<String, T> = src
}

fun <T> first(m: Map<String, T>): T = m.values.first()

fun <T, S : T> argument(m: Map<String, S>): T {
    val v: Map<String, T> = m
    return first<T>(m)
}

fun main() {}
