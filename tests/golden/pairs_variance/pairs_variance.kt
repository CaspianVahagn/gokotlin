interface Animal {
    fun name(): String
}

class Dog : Animal {
    override fun name(): String = "dog"
}

fun describe(p: Pair<Any, Animal>): String = "${p.first} ${p.second.name()}"

fun isPair(x: Any): Boolean = x is Pair<*, *>

fun main() {
    // Pair<out A, out B> is covariant: a Pair<Int, Dog> is a Pair<Any, Animal> (S3-27)
    val p: Pair<Int, Dog> = 1 to Dog()
    println(describe(p))
    val wide: Pair<Any, Animal> = p
    println(wide.second.name())
    val t: Triple<Any, Any, Animal> = Triple(1, "two", Dog())
    println(t.third.name())

    println(isPair(p))
    println(isPair("x"))
    val n: Any? = null
    println(n is Pair<*, *>)
    val nullable: Pair<Int, Int>? = null
    println(nullable is Pair<*, *>?)
    val h: Any = Pair(2, "b")
    println(h.hashCode())
    println(h is Pair<*, *>)
    println(h !is Pair<*, *>)
    val tri: Any = Triple(1, 2, 3)
    println(tri is Pair<*, *>)
    println(tri is Triple<*, *, *>)

    // a literal pair destructured in place is not made: its components are the arguments (S3-27)
    val (k, v) = 7 to "seven"
    println("$k $v")
    val (x, y, z) = Triple(1, 2, 3)
    println(x + y + z)
}
