// P-495: a Go string may hold bytes that are no UTF-8 (a slice through a code point). `for (c in s)` reads such a byte as U+FFFD and steps one byte,
// so `trimStart` / `trimEnd` / `replaceFirstChar` count one byte for it too (they counted the 3 of U+FFFD and sliced past the end). No JVM counterpart.
fun show(s: String) = println("" + s.length + " " + s.encodeToByteArray().joinToString())

fun main() {
    val half = "é".substring(1)
    val s = half + "a "
    show(s)
    show(s.trimStart { it != 'a' })
    show(s.trimEnd { it == ' ' })
    show(s.trimEnd { it != 'a' })
    show(s.replaceFirstChar { 'z' })
    show(s.replaceFirstChar { "zz" })
    show(half.trimStart { true })
    show(half.trimEnd { false })
    show(half.replaceFirstChar { 'z' })
    show("é x".replaceFirstChar { 'e' })
    show("😀é".trimStart { it.code > 1000 })
}
