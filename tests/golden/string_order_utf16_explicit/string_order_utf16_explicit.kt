// P-417: the order of a String is Go's (UTF-8 bytes = code points); the order of Kotlin/JVM (UTF-16 units) is asked for by name
import gokotlin.text.codePointAt
import gokotlin.text.codePointCount
import gokotlin.text.codePoints
import gokotlin.text.compareToUtf16
import gokotlin.text.utf16Comparator

fun main() {
    val bmp = "\uFFFF"
    val emoji = "\uD83D\uDE00"
    println(bmp < emoji) // Go: U+FFFF is below U+1F600; the JVM compares the unit U+D83D and says false
    println(bmp.compareTo(emoji) < 0)
    println(bmp.compareToUtf16(emoji))
    println(emoji.compareToUtf16(bmp))
    println("abc".compareToUtf16("abd"))
    println("same".compareToUtf16("same"))
    println(listOf(emoji, bmp, "a").sorted() == listOf("a", bmp, emoji))
    println(listOf(bmp, "a", emoji).sortedWith(utf16Comparator) == listOf("a", emoji, bmp))
    println(listOf("b", "a").sortedWith(utf16Comparator))
    println(emoji.codePointAt(0))
    println("aé😀".codePointCount(0, 7))
    println("aé😀".codePoints())
}
