// P-447 (NG-001): `===` of type parameters: one object for classes, lists, maps and functions (also one with equals), equality for numbers, strings and enums
open class Shape(val n: Int) { override fun equals(other: Any?) = other is Shape && other.n == n; override fun hashCode() = n }
class Sub(n: Int) : Shape(n)
class Plain(val n: Int)
interface Named { val name: String }
class Nm(override val name: String) : Named
enum class E { A, B }
fun <S : Any> MutableList<S>.removeIdentity(value: S): Boolean {
    val i = indexOfFirst { it === value }
    if (i < 0) return false
    removeAt(i)
    return true
}
fun <T> same(a: T, b: T) = a === b
fun <T> differ(a: T, b: T) = a !== b
fun <T : Shape> sameShape(a: T, b: T) = a === b
fun <T : Shape?> sameShapeN(a: T, b: T) = a === b
fun <T : Named> sameNamed(a: T, b: T?) = a === b
fun <T> sameAny(a: T, b: Any?) = a === b
fun <T> sameN(a: T?, b: T?) = a === b
fun <T : Any> isNull(a: T?) = a === null
class Box<T>(var v: T) { fun has(x: T) = v === x; fun hasOpt(x: T?) = x === v }
class Holder(val f: () -> Int)
fun adder(n: Int): () -> Int = { n + 1 }
fun main() {
    val a = Shape(1); val b = Shape(1)
    val xs = mutableListOf(a, b, Sub(1))
    println(xs.removeIdentity(b)); println(xs.size); println(xs.removeIdentity(b)); println(xs.contains(b))
    println(same(a, a)); println(same(a, b)); println(differ(a, b)); println(sameShape(a, b)); println(sameShape(a, a))
    println(sameShapeN<Shape?>(null, null)); println(sameShapeN<Shape?>(a, null)); println(sameShapeN(Sub(1), Sub(1)))
    val n = Nm("x"); println(sameNamed(n, n)); println(sameNamed(n, null)); println(sameNamed(n, Nm("x")))
    println(sameAny(a, a)); println(sameAny(a, b)); println(sameAny(a, null)); println(sameAny<Shape?>(null, null)); println(sameAny(a, "x"))
    println(sameN(a, a)); println(sameN<Shape>(null, null)); println(sameN(a, null)); println(sameN<Int>(null, null)); println(isNull<Shape>(null)); println(isNull(a))
    println(same(5, 5)); println(same(5, 6)); println(same<Int?>(null, null)); println(same<Int?>(5, 5)); println(same("a", "a")); println(same("a", "b")); println(same(E.A, E.A)); println(same(E.A, E.B))
    val l = listOf(1, 2); println(same(l, l)); println(same(l, listOf(1, 2)))
    val m = mutableListOf(1); println(same(m, m)); println(same(m, mutableListOf(1)))
    val mp = mapOf("a" to 1); println(same(mp, mp)); println(same(mp, mapOf("a" to 1)))
    val f = adder(1); println(same(f, f)); println(same(f, adder(1)))
    val box = Box(a); println(box.has(a)); println(box.has(b)); println(box.hasOpt(a)); println(box.hasOpt(null))
    val p = Plain(1); println(same<Any>(p, p)); println(same<Any>(p, Plain(1)))
}
