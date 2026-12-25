// P-517: `toCodePoints()` is the `List<Char>` of the code points, `concatToString()` and `String(chars)` the way back.
// Differs from JVM Kotlin by design (ADR-0061): there is no `toCodePoints()`, and a JVM `Char` is one UTF-16 unit.
val texts = listOf("abc", "\u00e9t\u00e9", "e\u0301te\u0301", "\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", "")

fun main() {
    for (s in texts) {
        val cps = s.toCodePoints()
        println("${cps.size} ${cps.map { it.code }} ${cps.concatToString() == s} ${cps.reversed().concatToString()}")
    }
    val broken = "a\u00e9b".substring(0, 2)
    println("${broken.length} ${broken.toCodePoints().map { it.code }} ${broken.toCodePoints().concatToString().length}")
    val cps = "h\u00e9llo".toCodePoints()
    println("${cps[1]} ${cps.indexOf('l')} ${cps.take(2).concatToString()} $cps")
    val chars = "h\u00e9llo".toCharArray()
    chars[0] = 'H'
    println(chars.concatToString())
    println(chars.concatToString(1, 3))
    println(String(chars))
    val built = mutableListOf('a', 'b')
    built.add('\u00e9')
    println(built.concatToString())
}
