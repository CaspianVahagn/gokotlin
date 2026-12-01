class P(val x: Int) {
    override fun equals(o: Any?) = o is P && o.x == x
    override fun hashCode() = x
    override fun toString() = "P(" + x + ")"
}

class Plain(val v: Int)

open class Named(val name: String) {
    override fun toString() = "named " + name
}

class Child(n: String) : Named(n)

interface Shape

class Dot(val d: Int) : Shape {
    override fun toString() = "dot " + d
}

fun describe(a: Any): String = "value " + a.toString()

fun main() {
    println("a" == "a")
    println(1 == 1)
    println(1.5 == 1.5)
    println(P(1) == P(1))
    println(P(1) != P(2))
    println(P(1) === P(1))
    println(null == null)
    println(P(1) == null)
    val p = P(1)
    println(p == p)
    val a: Any = P(1)
    println(a == P(1))
    println(a == 3)
    val nothing: P? = null
    println(nothing == P(1))
    println(p.toString())
    println("${p}")
    println(p.hashCode())
    println(p.equals(P(1)))
    println(Plain(1).equals(Plain(1)))
    println(Plain(1) == Plain(1))
    println(Child("kid"))
    println("${Child("kid")}")
    val s: Shape = Dot(2)
    println("$s")
    println(s.toString())
    println(a.toString())
    println(describe(P(3)))
    val boxed: Any = 2.5
    println(boxed)
    val none: Any? = null
    println(none)
    val small: Any = 1
    val word: Any = "a"
    println(small.hashCode())
    println(word.hashCode())
    println(boxed.hashCode())
    println(a.hashCode())
    val zero = 0.0
    val nan: Any = zero / zero
    val negZero: Any = -zero
    val posZero: Any = zero
    println(nan.hashCode())
    println(nan == nan)
    println(negZero == posZero)
    println(zero / zero == zero / zero)
}
