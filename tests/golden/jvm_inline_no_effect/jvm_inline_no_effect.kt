// P-514: `@JvmInline` changes nothing, and the compiler says so: the class may have several properties and a typed `equals`, `( )` reads by name, the other warnings are the same
@JvmInline
value class Two(val a: Int, val b: Int) {
    operator fun component1() = a * 100
    operator fun component2() = b * 100
}

@JvmInline
value class Id(val a: Int) {
    fun equals(other: Id): Boolean = true
}

@JvmInline
value class Meters(val value: Int) {
    operator fun component1() = value * 100
}

fun main() {
    println(Two(1, 2))
    println("${Id(1) == Id(2)} ${Id(1).equals(Id(2))}")
    val (b, a) = Two(1, 2)
    println("$b $a")
    val [x, y] = Two(1, 2)
    println("$x $y")
    val (value) = Meters(2)
    println(value)
    for ([cm] in listOf(Meters(3))) println(cm)
}
