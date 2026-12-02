data class P(val x: Int, val y: Int)

// nullable fields compare by value and print null
data class Named(val name: String?, val score: Int?)

// nested data classes use their own equals and toString
data class Line(val from: P, val to: P)

// a user-declared toString wins over the generated one
data class Tagged(val id: Int) {
    override fun toString() = "tagged " + id
}

// a Double or Float field compares as Kotlin/JVM does: NaN equals NaN, 0.0 is not -0.0 (S3-25); the `==` of user code is IEEE
data class Measure(val v: Double, val f: Float)

fun main() {
    val p = P(1, 2)
    println(p)
    println(p == P(1, 2))
    println(p === P(1, 2))
    println(p != P(2, 2))
    val q = p.copy(y = 5)
    println(q)
    println(p)
    println(q === p)
    println(p.copy() == p)
    val (a, b) = p
    println(a + b)
    println(Named("ann", 3) == Named("ann", 3))
    println(Named(null, null) == Named(null, null))
    println(Named(null, null))
    println(Named("bob", null))
    println(Named("bob", null) == Named("bob", 1))
    println(Named("bob", 1) == Named("bob", 1))
    val line = Line(P(0, 0), P(3, 4))
    println(line)
    println(line == Line(P(0, 0), P(3, 4)))
    println(line.to.x)
    println(Tagged(7))
    println(Tagged(7) == Tagged(7))
    println(P(1, 2).hashCode())
    println(p.hashCode() == P(1, 2).hashCode())
    val zero = 0.0
    val nan = zero / zero
    println(Measure(nan, 1.0f) == Measure(nan, 1.0f))
    println(Measure(nan, 1.0f) != Measure(nan, 1.0f))
    println(Measure(0.0, 0.0f) == Measure(-zero, 0.0f))
    println(Measure(1.0, 0.0f) == Measure(1.0, -0.0f))
    println(Measure(1.5, 2.5f) == Measure(1.5, 2.5f))
    println(Measure(nan, 0.0f) == Measure(1.0, 0.0f))
    println(nan == nan)
    println(zero == -zero)
}
