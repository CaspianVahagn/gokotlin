// P-500 part 1: the text functions of `String`: `ignoreCase`, `split(limit)`, ranges, `replaceBefore`, `toBoolean`, `toByte`, `isNullOrEmpty`, ...
// Indexes count bytes (ADR-0020, ADR-0061); none is printed for non-ASCII text here, so the output is that of JVM Kotlin.
val texts = listOf("abc", "\u00c9t\u00e9", "e\u0301te\u0301", "\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", "")

fun two() = 2

fun length(s: String?): Int = if (s.isNullOrEmpty()) 0 else s.length

fun blank(s: String?): String = if (s.isNullOrBlank()) "-" else s.uppercase()

fun main() {
    for (s in texts) {
        val up = s.uppercase()
        println("${s.equals(up, ignoreCase = true)} ${s.startsWith(up, ignoreCase = true)} ${s.endsWith(up, true)} ${up.contains(s, ignoreCase = true)} ${s.compareTo(up, ignoreCase = true)} ${s.contentEquals(up, true)}")
        println("${s.replace("\u00e9", "E", ignoreCase = true)}|${s.replaceFirst("t", "TT")}|${s.commonPrefixWith(up, ignoreCase = true)}|${s.commonSuffixWith(up)}")
        println("${s.split("t")} ${s.split("T", ignoreCase = true)} ${s.split("\u00e9", limit = 2)} ${s.removeSurrounding("\u00c9")} ${s.removeSurrounding("a", "c")}")
    }
    val s = "Hello, World"
    println(s.startsWith("hELLO", ignoreCase = true))
    println(s.startsWith('h', ignoreCase = true))
    println(s.endsWith('D', ignoreCase = true))
    println(s.contains('w', ignoreCase = true))
    println("${s.indexOf("o", ignoreCase = true)} ${s.indexOf('O', 5, true)} ${s.lastIndexOf("O", ignoreCase = true)} ${s.lastIndexOf('L', ignoreCase = true)} ${s.indexOf("zz", ignoreCase = true)}")
    println(s.indexOfAny(charArrayOf('o', ',')))
    println(s.indexOfAny(charArrayOf('w'), ignoreCase = true))
    println(s.indexOfAny(listOf("World", "llo")))
    println(s.indexOfAny(listOf("z"), 3))
    println(s.replace('l', 'L'))
    println(s.replaceFirst('l', 'L'))
    println(s.replaceFirst("L", "x", ignoreCase = true))
    println(s.replaceFirst('O', '0', ignoreCase = true))
    println("a,b;c".split(',', ';', limit = 2))
    println("a,b;c".split(",", ";", limit = 2))
    println("a,b,c".split(',', limit = 2))
    println("a,b,c".split(",", limit = 0))
    println("aXbxc".split("x", ignoreCase = true, limit = 2))
    println("aXbxc".split('x', ignoreCase = true))
    println("a\nb\r\nc".lineSequence().toList())
    println("a\nb".lines())

    println(s.substring(1..3))
    println(s.substring(two() until s.length))
    println(s.substring(0 until 0) + "|" + s.substring(1, 3) + s.subSequence(1, 3))
    println(s.slice(1..two()))
    println("[" + s.slice(2 until 0) + "]")
    println(s.slice(listOf(0, 2, 4)))
    println(s.removeRange(1, 3))
    println(s.removeRange(1..2))
    println(s.removeRange(2, 2))
    println(s.replaceRange(1, 3, "XY"))
    println(s.replaceRange(1..two(), "-"))
    println("${s.lastIndex} ${"".lastIndex}")
    for (i in "ab".indices) println(i)
    println(s.replaceBefore("l", "X"))
    println(s.replaceAfter("l", "X"))
    println(s.replaceBeforeLast('l', "X"))
    println(s.replaceAfterLast('l', "X"))
    println(s.replaceBefore("z", "X"))
    println(s.replaceAfter('z', "X", "none"))
    println(s.regionMatches(7, "world", 0, 5))
    println(s.regionMatches(7, "world", 0, 5, ignoreCase = true))
    println(s.regionMatches(-1, "world", 0, 5))
    println("abc".equals("abc"))
    val other: String? = null
    println("abc".equals(other))
    println(other.equals(null, ignoreCase = true))
    println("abc".equals(other, ignoreCase = true))
    println("abc".contentEquals("abc"))
    println("${length(null)} ${length("")} ${length("ab")} ${blank(null)} ${blank("  ")} ${blank("x")}")

    println("${"true".toBoolean()} ${"TRUE".toBoolean()} ${"yes".toBoolean()} ${(null as String?).toBoolean()}")
    println("${"yes".toBooleanStrictOrNull()} ${"false".toBooleanStrictOrNull()} ${"true".toBooleanStrict()}")
    println("${"12".toByte()} ${"-128".toByte()} ${"300".toByteOrNull()} ${"7f".toByte(16)} ${"12".toShort()} ${"40000".toShortOrNull()} ${"101".toShort(2)}")
    println("${"12".toUInt()} ${"4294967296".toUIntOrNull()} ${"255".toUByte()} ${"256".toUByteOrNull()} ${"65535".toUShort()} ${"-1".toUShortOrNull()}")
    for (f in listOf<() -> Any>({ "300".toByte() }, { "x".toShort() }, { "-1".toUInt() }, { "yes".toBooleanStrict() }, { "a".split(",", limit = -1) }, { "abc".removeRange(2, 1) })) {
        try {
            println(f())
        } catch (e: NumberFormatException) {
            println(e.message)
        } catch (e: IllegalArgumentException) {
            println(e.message)
        } catch (e: IndexOutOfBoundsException) {
            println(e.message)
        }
    }
}
