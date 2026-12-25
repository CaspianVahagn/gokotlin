// P-516: `take`, `drop`, `takeLast`, `dropLast`, `chunked`, `windowed`, `count()` and `last()` count characters (code points, ADR-0061).
// Differs from JVM Kotlin by design: there these functions count UTF-16 units, so the flag and the family print halves of surrogate pairs and count more.
val texts = listOf("abc", "\u00e9t\u00e9", "e\u0301te\u0301", "\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", "")

fun show(s: String) = s.toList().map { it.code }

fun main() {
    for (s in texts) {
        for (n in listOf(0, 1, 2, 99)) {
            println("$n ${show(s.take(n))} ${show(s.drop(n))} ${show(s.takeLast(n))} ${show(s.dropLast(n))} ${s.take(n) + s.drop(n) == s} ${s.dropLast(n) + s.takeLast(n) == s}")
        }
        println("count=${s.count()} ${s.count { it == 't' }} last=${if (s.isEmpty()) 0 else s.last().code}")
    }
    println("\u00e9t\u00e9".first().uppercase() + "\u00e9t\u00e9".drop(1))
    println("h\u00e9llo w\u00f6rld".take(20) + "|" + "h\u00e9llo w\u00f6rld".take(7))
    println("abcdef".chunked(4))
    println("\u00e9t\u00e9s\u00e9".chunked(2) { "$it!" })
    println("\u00e9bcd".windowed(2))
    println("abcd".windowed(3, 2, partialWindows = true))
    println("abcd".windowed(3, 2, true) { it.length })
    println("".chunked(3))
    println("".windowed(2))
    try {
        "a".take(-1)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    try {
        "a".chunked(0)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    try {
        "a".windowed(1, 0)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    try {
        "".last()
    } catch (e: NoSuchElementException) {
        println(e.message)
    }

    // the warning: a byte position (right for these ASCII texts only)
    val line = "key: value"
    println(line.take(line.indexOf(':')))
    println(line.drop("key: ".length))
    println(line.take(line.length - 1))
    println(line.takeLast(line.length - line.indexOf(':')))
    println(line.dropLast(line.length - 3))
    val cut = line.indexOf(':')
    println(line.take(cut))
    println(line.substring(0, line.indexOf(':')))
    println(listOf(1, 2, 3).take(line.length))
}
