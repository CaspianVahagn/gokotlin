// P-520 (ADR-0061 section 4): graphemes, what a reader calls a character. JVM Kotlin has none of these functions; the expected output is that of the same
// program on the JVM with the functions written over the regex `\X`, byte indexes and broken UTF-8 apart.
import gokotlin.text.dropGraphemes
import gokotlin.text.dropLastGraphemes
import gokotlin.text.graphemeBoundaryAfter
import gokotlin.text.graphemeBoundaryBefore
import gokotlin.text.graphemeCount
import gokotlin.text.graphemes
import gokotlin.text.takeGraphemes
import gokotlin.text.takeLastGraphemes

const val FLAG = "\uD83C\uDDE9\uD83C\uDDEA"
const val FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
const val THUMB = "\uD83D\uDC4D\uD83C\uDFFD"

val texts = listOf(
    "", "abc", "\u00e9t\u00e9", "e\u0301te\u0301", FLAG, FAMILY, "a${FLAG}${FLAG}b$THUMB",
    "a\r\nb\n\r", "\u0915\u094D\u0937\u093F\u0915", "\u1112\u1161\u11AB\uAE00", "\uD83C\uDDE9",
)

// the code points in hex: the terminal does not decide what the output looks like
fun String.hex(): String {
    val sb = StringBuilder()
    for (c in this) {
        if (sb.isNotEmpty()) sb.append(' ')
        sb.append(c.code.toString(16))
    }
    return sb.toString()
}

fun shorten(title: String, max: Int): String = if (title.graphemeCount() <= max) title else title.takeGraphemes(max - 1) + "\u2026"

fun backspace(text: String, cursor: Int): String = text.removeRange(text.graphemeBoundaryBefore(cursor), cursor)

fun main() {
    for (s in texts) {
        println("${s.graphemeCount()}: ${s.graphemes().joinToString(" | ") { it.hex() }}")
        println("  ${s.takeGraphemes(2).hex()} / ${s.dropGraphemes(2).hex()} / ${s.takeLastGraphemes(1).hex()} / ${s.dropLastGraphemes(1).hex()}")
    }

    // a loop that ends early, and a local named like the Go package
    for (grapheme in texts[6].graphemes()) {
        if (grapheme == THUMB) break
        println(grapheme.length)
    }
    println(texts[6].graphemes().filter { it.length > 1 }.map { it.length }.toList())
    println("x$FLAG".graphemes().withIndex().last().index)
    val counts = texts.map { it.graphemeCount() }
    println(counts)

    println(shorten("ab$FLAG$FAMILY", 3) == "ab\u2026")
    println(backspace("ab$FLAG", 10) == "ab")
    println(backspace("", 0) == "")

    // byte indexes: from every index to the left and to the right
    val s = "ae\u0301$FLAG"
    println((0..s.length).map { s.graphemeBoundaryBefore(it) })
    println((0..s.length).map { s.graphemeBoundaryAfter(it) })

    // a byte that is not valid UTF-8 is a grapheme of its own and keeps its value
    val broken = "a" + "\u00e9".substring(0, 1) + "\u0301b"
    println("${broken.graphemeCount()} ${broken.graphemes().map { it.length }.toList()} ${broken.graphemes().joinToString("") == broken}")

    for (bad in listOf<() -> Any>({ "a".takeGraphemes(-1) }, { "a".dropLastGraphemes(-2) }, { "a".graphemeBoundaryBefore(2) }, { "a".graphemeBoundaryAfter(-1) })) {
        try {
            println(bad())
        } catch (e: IllegalArgumentException) {
            println("IllegalArgumentException: ${e.message}")
        } catch (e: IndexOutOfBoundsException) {
            println("IndexOutOfBoundsException: ${e.message}")
        }
    }
}
