// P-475: equality of boxed values: a nullable value class in a list, a map or an Any, Double? / Float? properties of a data class, a type parameter spelled
// like the receiver of its class.
@JvmInline
value class Id(val v: String)

@JvmInline
value class Num(val v: Int)

@JvmInline
value class Ids(val v: List<Int>)

data class D(val d: Double?, val f: Float?)

data class Holder(val id: Id?, val ids: List<Id?>)

class Ox<o>(val v: o) {
    fun get(): o = v
}

private fun same(a: Any?, b: Any?) {
    println("${a == b} ${a?.hashCode() == b?.hashCode()}")
}

private fun doubles(a: Double?, b: Double?) = a == b

fun main() {
    val a: List<Id?> = listOf(Id("a"), null)
    val b: List<Id?> = listOf(Id("a"), null)
    println(a == b)
    println(a == listOf(Id("b"), null))
    println(a.contains(Id("a")))
    println(a.indexOf(null))
    val m1: Map<String, Id?> = mapOf("k" to Id("a"))
    val m2: Map<String, Id?> = mapOf("k" to Id("a"))
    println(m1 == m2)
    val x: Any? = a[0]
    val y: Any? = b[0]
    same(x, y)
    same(x, Id("a"))
    same(a, b)
    same(m1, m2)
    same(listOf(listOf<Id?>(Id("a"))), listOf(listOf<Id?>(Id("a"))))
    println(a[0] == b[0])

    val n: List<Num?> = listOf(Num(1))
    println(n == listOf<Num?>(Num(1)))
    println(n == listOf<Num?>(Num(2)))
    val i: List<Ids?> = listOf(Ids(listOf(1)))
    println(i == listOf<Ids?>(Ids(listOf(1))))
    same(i, listOf<Ids?>(Ids(listOf(1))))
    same(Holder(Id("a"), a), Holder(Id("a"), b))

    val zero = 0.0
    val nan = zero / zero
    same(D(nan, nan.toFloat()), D(nan, nan.toFloat()))
    println(D(nan, null) == D(nan, null))
    println(D(0.0, null) == D(-zero, null))
    println(D(null, 0f) == D(null, -0f))
    println(D(null, null) == D(null, null))
    println(D(1.5, null) == D(null, null))
    // two Double? in the program stay IEEE
    println("${doubles(nan, nan)} ${doubles(0.0, -zero)}")

    println(Ox(1).get() + 1)
}
