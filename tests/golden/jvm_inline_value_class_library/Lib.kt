package lib

// P-514: another Go package reads value classes through the header: `( )` reads the properties by name, also of a class with `@JvmInline`. The warning about that annotation is the library's
@JvmInline
value class Meters(val value: Int) {
    operator fun component1() = value * 100
}

value class Span(val start: Int, val stop: Int) {
    operator fun component1() = start
    operator fun component2() = stop
}

value class Id(val a: Int, val b: Int) {
    @Suppress("TYPED_EQUALS_NOT_USED")
    fun equals(other: Id): Boolean = a == other.a
}
