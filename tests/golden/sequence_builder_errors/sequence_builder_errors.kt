// P-505: what stays an error: a `yield` in a `finally` (also through a helper, yieldAll and an inlined function), the builders that would need a pulled iterator.
suspend fun SequenceScope<Int>.ends() { yield(1) }
inline fun twice(f: () -> Unit) { try { f() } finally { f() } }

fun main() {
    println(sequence { try { yield(1) } finally { yield(2) } }.toList())
    println(sequence { try { yield(1) } finally { ends() } }.toList())
    println(sequence { try { yield(1) } finally { sequence { yield(3) }.toList(); yieldAll(listOf(1)) } }.toList())
    println(sequence { twice { println("x"); yield(5) } }.toList())
    println(sequence { yield(1) }.iterator().next())
}
