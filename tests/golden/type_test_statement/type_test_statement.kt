// P-833: a type test whose value nobody reads (`x is String` as a statement, or in front of something that throws) leaves its operand only
class K(val a: Any) { val g: Any get() { println("get"); return a } }
fun f(p: Any?, q: Any) { p is String; q !is Int; val only = q; only is Int; (q as? Int) is Int }
fun main() {
    f(1, 2); K(3).g is Int; val k = K(3); k.g is Int; k.a is Int
    val v = run { println("v"); 4 as Any? }
    v is String
    try { (null as String?)!! is String } catch (e: NullPointerException) { println("npe") }
    listOf<Any>(1, "a").forEach { it is String }
    listOf<Any>(1, "a").forEach { e -> run { println(e); e as Any? } is String }
    for (e in listOf<Any>(1)) e is Int
    try { println((run { println(1); (-4) as Any? } is String) xor requireNotNull(null as Boolean?)) } catch (e: IllegalArgumentException) { println("arg") }
}
