// P-518: what Kotlin 2.5 has and would mean something else here is no name, and the API needs the opt-in.
@file:OptIn(ExperimentalUnicodeApi::class)

import kotlin.text.unicode.*

fun main() {
    val c = CodePoint(65)
    println(c.size)
    println(c.isBasic)
    println(c.isSupplementary)
    println(c.toSurrogatePair())
    println(CodePoint.fromSurrogatePair('a', 'b'))
}
