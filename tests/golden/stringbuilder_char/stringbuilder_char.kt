// P-501: the changes and reads of a `StringBuilder` and the functions of `Char`.
// Differs from JVM Kotlin by design (ADR-0061): an index counts bytes, so the builder functions with an index are shown on ASCII text,
// `deleteCharAt` inside a character removes it, `set` there throws, and a flag is two characters, not four UTF-16 units.
val texts = listOf("abc", "\u00e9t\u00e9", "e\u0301te\u0301", "\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", "")

fun edit(sb: StringBuilder) {
    sb.insert(0, '<').append('>').reverse()
}

fun main() {
    println(buildString { append("abc"); insert(1, "X") })
    println(buildString { append("abc"); insert(3, 1); insert(0, 'c'); insert(0, 2.5); insert(0, 7L); insert(0, true); insert(0, null as Any?) })
    println(buildString { append("abc"); insert(1, listOf(1, 2)); insert(0, charArrayOf('x', 'y')) })
    println(buildString { append("abc"); reverse() })
    println(buildString { append("abc"); deleteCharAt(1) })
    println(buildString { append("abcdef"); delete(1, 3) })
    println(buildString { append("abcdef"); delete(3, 99) })
    println(buildString { append("abc"); set(1, 'X') })
    println(buildString { append("abc"); this[1] = '\u00e9' })
    println(buildString { append("abc"); setCharAt(1, 'Y') })
    println(buildString { append("a", "b", 1, null, 'c') })
    println(buildString { append("abc"); replace(0, 1, "XX") })
    println(buildString { append("abc"); setRange(1, 99, "Z") })
    println(buildString { append("abcdef", 1, 3) })
    println(buildString { appendLine(42); appendLine(1.5); appendLine('c'); appendLine(7L); appendLine(false); appendLine(listOf(1)); appendLine(charArrayOf('o', 'k')) })
    println(StringBuilder("abc").indexOf("c"))
    println(StringBuilder("abcabc").lastIndexOf("b"))
    println(StringBuilder("abc")[1])
    println(StringBuilder(16).append("x").toString())
    println(StringBuilder("abc").substring(1))
    println(StringBuilder("abc").substring(1, 2))
    println(StringBuilder("abc").contains("b"))
    println('z' in StringBuilder("abc"))
    println(StringBuilder("abc").lastIndex)
    println(StringBuilder().lastIndex)
    println(StringBuilder("a").apply { appendRange("xyz", 1, 2) }.toString())
    println(StringBuilder("a").appendRange(charArrayOf('x', 'y', 'z'), 1, 3).append(charArrayOf('!')))
    val sb = StringBuilder("abc")
    val before = sb.toString()
    edit(sb)
    val same = sb.deleteCharAt(sb.length - 1)
    println("$sb $same $before")
    for (s in texts) {
        val b = StringBuilder(s)
        b.reverse()
        println(b)
    }
    val empty = StringBuilder()
    try {
        empty.deleteCharAt(0)
    } catch (e: IndexOutOfBoundsException) {
        println("deleteCharAt: IndexOutOfBoundsException")
    }
    try {
        StringBuilder("ab").insert(3, "x")
    } catch (e: IndexOutOfBoundsException) {
        println("insert: IndexOutOfBoundsException")
    }
    try {
        StringBuilder("ab").delete(2, 1)
    } catch (e: IndexOutOfBoundsException) {
        println("delete: IndexOutOfBoundsException")
    }
    try {
        StringBuilder("ab")[5] = 'x'
    } catch (e: IndexOutOfBoundsException) {
        println("set: IndexOutOfBoundsException")
    }

    // inside a character: a byte index
    val t = StringBuilder("\u00e9t\u00e9")
    t.deleteCharAt(t.length - 1)
    println(t)
    try {
        t[1] = 'x'
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }

    println("a1b2".mapNotNull { it.digitToIntOrNull() })
    println('7'.digitToInt())
    println('f'.digitToInt(16))
    println('\u0663'.digitToInt())
    println('x'.digitToIntOrNull())
    println('z'.digitToIntOrNull(36))
    println(7.digitToChar())
    println(11.digitToChar(16))
    for (f in listOf<() -> Any>({ 'x'.digitToInt() }, { 'x'.digitToInt(16) }, { 10.digitToChar() }, { 16.digitToChar(16) }, { '1'.digitToInt(37) }, { 1.digitToChar(1) }, { Char(-1) })) {
        try {
            println(f())
        } catch (e: IllegalArgumentException) {
            println(e.message)
        }
    }
    println(Char(97))
    println('a'.equals('A', ignoreCase = true))
    println("${'a'.isISOControl()} ${'\n'.isISOControl()}")
    println("a".first().titlecase() + 'a'.titlecaseChar() + '\u00df'.titlecase())
    println('a' + "b")
    val c = '\u00e9'
    var reversed = ""
    for (x in "abc") reversed = x + reversed
    println(c + reversed)
    println('a' + 1)
    println('b' - 'a')
}
