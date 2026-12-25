// P-496: an enum entry whose argument is `Nothing` has no Go form: a diagnostic
fun fail(): Nothing = throw IllegalStateException("f")
enum class E(val n: Int) { A(1), B(fail()) }
fun main() { println(1) }
