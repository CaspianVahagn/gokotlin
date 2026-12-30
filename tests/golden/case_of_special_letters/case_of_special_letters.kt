// P-798: uppercase() and lowercase() are Go's strings.ToUpper and ToLower, one letter for one letter
// (ADR-0059: Go has a rule, so Go wins). The comments give what JVM Kotlin prints (run on the JVM).
fun main() {
    // letters that JVM Kotlin writes with two or more when they become capital
    println("Grüße".uppercase())          // GRÜSSE
    println("ﬁn ﬂag".uppercase())         // FIN FLAG
    println("ŉ ǰ ΐ և".uppercase())        // ʼN J̌ Ϊ́ ԵՒ
    println('ﬁ'.uppercase())              // FI

    // the capital I with a dot becomes a plain i
    println("İSTANBUL".lowercase())       // i̇stanbul
    println("İ".lowercase() == "i")       // false

    // a sigma at the end of a word stays the sigma of the middle
    println("ΟΔΟΣ ΚΑΙ".lowercase())       // οδος και
    println("ΟΔΟΣ".lowercase().endsWith('\u03C2')) // true

    // the same on both
    println('ß'.uppercase())              // SS
    println('İ'.lowercase())              // i̇
    println('ß'.uppercaseChar())          // ß
    println('İ'.lowercaseChar())          // i
    println("οδός".uppercase())           // ΟΔΌΣ
    println("ẞ".equals("ß", ignoreCase = true))       // true
    println("ΟΔΟΣ".equals("οδοσ", ignoreCase = true)) // true

    // the way to the JVM's text: replace the letter first
    println("Grüße".replace("ß", "SS").uppercase())        // GRÜSSE
    println("İSTANBUL".replace("İ", "i\u0307").lowercase()) // i̇stanbul
    val word = "ΟΔΟΣ".lowercase()
    println(if (word.endsWith('σ')) word.dropLast(1) + '\u03C2' else word) // οδος
}
