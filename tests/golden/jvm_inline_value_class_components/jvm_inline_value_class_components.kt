// P-514: a `@JvmInline` class is an inline class, as on the JVM: `( )` calls `componentN()`, under any name. Without the annotation the names are property names.
@JvmInline
value class Meters(val value: Int) {
    operator fun component1() = value * 100
    operator fun component2() = "cm"
}

value class Feet(val value: Int) {
    operator fun component1() = value * 12
}

fun main() {
    val (value, unit) = Meters(2)
    println("$value $unit")
    for ((n, u) in listOf(Meters(3))) println("$n $u")
    listOf(Meters(4)).forEach { (cm) -> println(cm) }
    println("${Meters(1) == Meters(1)} ${Meters(1)} ${setOf(Meters(1), Meters(1)).size} ${mapOf(Meters(1) to "m")[Meters(1)]}")
    val any: Any = Meters(5)
    println("${any is Meters} ${any == Meters(5)} ${any.hashCode() == Meters(5).hashCode()}")
    run { val (value) = Feet(2); println(value) }
    run { val [inches] = Feet(2); println(inches) }
}
