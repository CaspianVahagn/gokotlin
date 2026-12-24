// P-481 (Q1185): a hand-written `equals` gets the value of a nullable box (`Int?` of a type parameter, of a list), not the box: `is Int`, `==`, `when`, a lambda, a helper.
enum class Co { RED, BLUE }
@JvmInline value class Vid(val n: Int)
class A1(val n: Int) { override fun equals(other: Any?): Boolean = other == n; override fun hashCode() = n }
class A2(val n: Int) {
    override fun equals(other: Any?): Boolean = when (other) { null -> false; is Int -> other == n; is String -> other.length == n; is A2 -> other.n == n; else -> false }
    override fun hashCode() = n
}
class A3(val s: String) { override fun equals(other: Any?): Boolean { val o = other as? String ?: return false; return o == s }; override fun hashCode() = 0 }
class A4(val c: Co) { override fun equals(other: Any?): Boolean = other == c; override fun hashCode() = 0 }
class A5(val v: Vid) { override fun equals(other: Any?): Boolean = other is Vid && other.n == v.n; override fun hashCode() = 0 }
class A6(val s: String) { override fun equals(other: Any?): Boolean = other.toString() == s; override fun hashCode() = 0 }
class A7(val s: String) { override fun equals(other: Any?): Boolean { val f = { other is Int }; return f() }; override fun hashCode() = 0 }
class A8(val s: String) { override fun equals(other: Any?): Boolean = helper(other); private fun helper(o: Any?) = o is Long && o == 5L; override fun hashCode() = 0 }
class A9(val n: Int) { override fun equals(other: Any?): Boolean = other is Number && other.toInt() == n; override fun hashCode() = 0 }
class B3(val n: Int) { override fun equals(other: Any?): Boolean { if (other !is Int) return false; val k: Int = other; return k + 0 == n }; override fun hashCode() = 0 }
fun <T> eq(a: Any, b: T) = a == b
fun <T> eqn(a: Any, b: T?) = a == b
fun <T> lst(a: Any?, b: List<T>) = listOf(a) == b
fun main() {
    val i: Int? = 5; val s: String? = "abcde"; val c: Co? = Co.RED; val v: Vid? = Vid(5); val l: Long? = 5L; val n: Int? = null
    for (a in listOf<Any>(A1(5), A2(5), A3("abcde"), A4(Co.RED), A5(Vid(5)), A6("5"), A6("RED"), A7(""), A8(""), A9(5), B3(5))) {
        println("${eq(a, i)} ${eq(a, s)} ${eq(a, c)} ${eq(a, v)} ${eq(a, l)} ${eq(a, n)} | ${eqn(a, i)} ${eqn(a, 5)} ${eqn(a, s)} | ${lst(a, listOf(i))} ${lst(a, listOf(s))} ${lst(a, listOf(c))} ${lst(a, listOf(v))} ${lst(a, listOf(l))} ${lst(a, listOf(n))}")
    }
    println(listOf<Any?>(A1(5)).contains(i as Any?)); println(mapOf("a" to A1(5)) == mapOf<String, Any?>("a" to i))
}
