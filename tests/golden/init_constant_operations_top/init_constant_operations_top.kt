// P-879: `"abc".substring(5)` at the top level ends the program before main, as on the JVM; the other initialisers run, each argument once and in order.
val ok = "abc".substring(3) + "abc".substring(1, 2)
var n = 0
fun next(): Int { n++; return n }
fun made(s: String): String { println("made $s"); return s }
val cut = made("abcdef").substring(next(), next() + 2)
val at = made("abcabc").indexOf(made("c"), next() - 1)
val shown = println("$ok $cut $at")
val fails = "abc".substring(5)

fun main() {
    println("main $fails")
}
