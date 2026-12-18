// P-380 (ADR-0056 Q-c): an `internal` fixed-size table of the main sources, read by the tests of the same module (tables_test.kt): both see the Go array
internal val charFlags: IntArray = IntArray(256).also {
    for (c in '0'..'9') it[c.code] = 1
    for (c in 'a'..'z') it[c.code] = 2
}

internal fun flagOf(c: Char): Int = charFlags[c.code and 0xff]

fun countFlags(flags: IntArray, flag: Int): Int = flags.count { it == flag }

fun main() {
    println(flagOf('7'))
    println(countFlags(charFlags, 2))
}
