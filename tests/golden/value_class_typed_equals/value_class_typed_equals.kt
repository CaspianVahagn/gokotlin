// P-514: a typed `equals` of a value class does not decide `==` since Kotlin 2.5 (it did in 2.4): a warning. The way out is `equals(other: Any?)`.
value class Id(val a: Int, val b: Int) {
    fun equals(other: Id): Boolean = a == other.a
}

value class Key(val a: Int, val b: Int) {
    override fun equals(other: Any?): Boolean = other is Key && a == other.a
    override fun hashCode(): Int = a
}

/** Both: `==` calls the overridden one, no warning. */
value class Both(val a: Int, val b: Int) {
    fun equals(other: Both): Boolean = a == other.a
    override fun equals(other: Any?): Boolean = other is Both && equals(other)
    override fun hashCode(): Int = a
}

fun main() {
    println("${Id(1, 2) == Id(1, 3)} ${Id(1, 2).equals(Id(1, 3))} ${Id(1, 2) == Id(1, 2)} ${setOf(Id(1, 2), Id(1, 3)).size}")
    println("${Key(1, 2) == Key(1, 3)} ${Key(1, 2) == Key(2, 2)} ${setOf(Key(1, 2), Key(1, 3)).size}")
    println("${Both(1, 2) == Both(1, 3)} ${listOf(Both(1, 2)).contains(Both(1, 9))}")
}
