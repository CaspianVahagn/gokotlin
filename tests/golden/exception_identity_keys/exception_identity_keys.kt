// P-729: `===` of stdlib exception types, and sets and map keys of them: identity, or the equals of a class that has one
object Err : Exception("obj")
object Missing : Exception("missing")
fun missing(e: Exception) = when (e) { Missing -> "missing"; Err -> "err"; else -> "other" }
class Boom(m: String) : RuntimeException(m)
open class Base(m: String) : Exception(m)
class Sub : Base("sub")
class Keyed(val k: Int) : Exception("k$k") {
    override fun equals(other: Any?) = other is Keyed && other.k == k
    override fun hashCode() = k
}
class Only(val k: Int) : Exception("only") {
    override fun equals(other: Any?) = other is Only && other.k == k
}
interface Marker
class Marked : Exception("marked"), Marker
fun <T> same(a: T, b: T) = a === b
fun <T> count(xs: List<T>): Int = xs.toSet().size
fun pick(i: Int): Exception? = if (i == 0) null else Err
fun mine(i: Int): Boom? = if (i == 0) null else Boom("x")
fun thr(): Throwable = Err

fun main() {
    try { throw Err } catch (e: Exception) { println(e === Err); println(e !== Err) }
    val a: Throwable = IllegalStateException("a")
    val b: Throwable = IllegalStateException("a")
    val c = a
    println("${a === b} ${a === c} ${a !== b} ${a == b} ${a == c}")
    val boom = Boom("boom")
    val up: RuntimeException = boom
    println("${up === boom} ${boom === up} ${up === a}")
    val s = Sub()
    val base: Base = s
    val ex: Exception = s
    println("${base === ex} ${ex === base} ${ex === s}")
    val m = Marked()
    val mk: Marker = m
    val me: Exception = m
    println("${mk === me} ${me === mk} ${mk !== me}")
    val n1: Exception? = pick(0)
    val n2: Boom? = mine(0)
    val n3: Exception? = pick(1)
    println("${n1 === n2} ${n2 === n1} ${n2 === n3} ${n3 === Err} ${n1 === null} ${n3 !== null} ${n1 === n3}")
    val o: Any = a
    println("${o === a} ${a === o} ${thr() === Err}")
    println("${same(a, b)} ${same(a, c)} ${same<Throwable>(Err, thr())}")
    if (o is Exception) println(o === a)
    val set = setOf<Throwable>(a, b, a, Err, thr())
    println("${set.size} ${a in set} ${IllegalStateException("a") in set} ${Err in set}")
    val keys = setOf<Exception>(Keyed(1), Keyed(1), Keyed(2), Only(1), Only(1), m, m, s)
    println("${keys.size} ${Keyed(2) in keys} ${m in keys}")
    val map = mutableMapOf<Throwable, Int>()
    map[a] = 1; map[b] = 2; map[a] = 3; map[Keyed(5)] = 4; map[Keyed(5)] = 6
    println("${map.size} ${map[a]} ${map[b]} ${map[Keyed(5)]} ${map[RuntimeException()]}")
    val lm = linkedMapOf<Exception, String>(Err to "e", boom to "b")
    for ((k, v) in lm) println("${k === Err} $v")
    val ls = linkedSetOf<Throwable>(a, b, c)
    println(ls.size)
    val errs: List<Throwable> = listOf(a, b, a)
    println("${errs.toSet().size} ${errs.distinct().size} ${errs.groupBy { it }.size} ${errs.toMutableSet().remove(a)}")
    val hs = HashSet<RuntimeException>()
    println("${hs.add(boom)} ${hs.add(boom)} ${hs.contains(boom)}")
    println(setOf(a, b).size)
    println(mapOf(Pair<Throwable, Int>(a, 1) to 2)[Pair(a, 1)])
    println(setOf(boom, Boom("boom")).size)
    println(count<Throwable>(errs))
    try { throw Missing } catch (e: Exception) { println("${e === Missing} ${e !== Missing} ${e === Err} ${missing(e)} ${missing(Err)} ${missing(boom)}") }
}
