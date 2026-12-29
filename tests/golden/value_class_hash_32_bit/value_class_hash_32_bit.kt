// P-806: the generated `hashCode` of a value class with several properties is the 32-bit number of the JVM.
value class V2(val a: Double, val b: Double)
value class V3(val x: Int, val s: String, val n: String?)
value class One(val v: V2)
class Own(val x: Int, val y: Int) {
    override fun hashCode(): Int = 31 * x + y
    override fun equals(other: Any?): Boolean = other is Own && x == other.x && y == other.y
}
value class VO(val o: Own, val k: Int)
data class H(val v: V2, val w: V2?)
fun erased(x: Any?) = x.hashCode()
fun <T> generic(x: T) = x.hashCode()
fun main() {
    val v = V2(1.0, 2.0)
    println("${v.hashCode()} ${erased(v)} ${generic(v)} ${One(v).hashCode()} ${V3(2000000000, "hello world", null).hashCode()} ${V3(-1, "hello world", "zz").hashCode()}")
    println("${VO(Own(2000000000, 7), 3).hashCode()} ${H(v, null).hashCode()} ${H(v, v).hashCode()} ${(v to v).hashCode()} ${listOf(v).hashCode()}")
    println(V3(1, "a", "b") in setOf(V3(1, "a", "b")))
    println(v in linkedSetOf<Any>(V2(1.0, 2.0)))
}
