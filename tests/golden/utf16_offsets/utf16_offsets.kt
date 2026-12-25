// P-519: `utf16Length()` and the conversion between byte indexes and UTF-16 offsets (ADR-0061 section 7).
// JVM Kotlin has none of these; `utf16Length()` is its `length`.
import gokotlin.text.indexOfUtf16Offset
import gokotlin.text.utf16Length
import gokotlin.text.utf16OffsetOf

val texts = listOf("abc", "\u00e9t\u00e9", "e\u0301te\u0301", "\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", "")

fun main() {
    for (s in texts) {
        val offsets = mutableListOf<Int>()
        for (i in 0..s.length) offsets.add(s.utf16OffsetOf(i))
        val indexes = mutableListOf<Int>()
        for (o in 0..s.utf16Length()) indexes.add(s.indexOfUtf16Offset(o))
        println("${s.length} ${s.utf16Length()} $offsets $indexes")
    }
    val broken = "a\u00e9b".substring(0, 2)
    println("${broken.utf16Length()} ${broken.utf16OffsetOf(2)} ${broken.indexOfUtf16Offset(2)}")
    for (bad in listOf(-1, 9)) {
        try {
            println("abc".utf16OffsetOf(bad))
        } catch (e: IndexOutOfBoundsException) {
            println(e.message)
        }
        try {
            println("abc".indexOfUtf16Offset(bad))
        } catch (e: IndexOutOfBoundsException) {
            println(e.message)
        }
    }
}
