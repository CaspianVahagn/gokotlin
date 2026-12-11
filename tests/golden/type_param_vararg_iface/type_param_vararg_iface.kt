interface Named
class Tag(val s: String) : Named
fun vn(vararg ns: Named?) = ns.joinToString(" ") { if (it == null) "null" else "named" }
fun <T : Named?> va(t: T) = vn(t, Tag("x"))
fun main() {
    println(va<Tag?>(null))
    println(va<Tag?>(Tag("y")))
}
