// P-514: the rules of the JVM for a `@JvmInline` class: one property, no typed `equals`. Without the annotation both are allowed.
@JvmInline
value class Two(val a: Int, val b: Int)

@JvmInline
value class Id(val a: Int) {
    fun equals(other: Id): Boolean = true
}

fun main() {
    println(Two(1, 2))
    println(Id(1) == Id(2))
}
