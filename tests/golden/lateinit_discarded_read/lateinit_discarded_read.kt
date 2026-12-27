// P-666: a read of an unset lateinit local or property whose value nothing uses throws, as in Kotlin.

inline fun <T> late(f: () -> T): String = if (f() is String) "s" else "o"
inline fun <T> twice(f: () -> T) { f(); f() }
inline fun <T> pass(f: () -> T): T = f()
fun run2(f: () -> Unit) = f()
fun <T> first(x: T, n: Int): Int = n
class Box { lateinit var name: String; lateinit var list: MutableList<Int>
    fun read() { name }
    fun readList() { list; println("list read") }
}
class Other
lateinit var top: String
lateinit var topOther: Other
fun t(label: String, f: () -> Unit) { try { f(); println("$label none") } catch (e: Exception) { println("$label not set") } }
fun cond() = true
fun main() {
    lateinit var s: String
    lateinit var o: Other
    try { println(late { s }) } catch (e: Exception) { println("a not set") }
    try { s; println("none") } catch (e: Exception) { println("b not set") }
    try { o; println("none") } catch (e: Exception) { println("c not set") }
    t("top") { top }
    t("topOther") { topOther }
    val b = Box()
    t("member") { b.name }
    t("member2") { b.read() }
    t("member3") { b.readList() }
    t("memberLate") { println(late { b.name }) }
    t("topLate") { println(late { top }) }
    t("twice") { twice { s } }
    t("pass") { pass { s } }
    t("passTop") { pass { top } }
    t("if") { if (cond()) s else o }
    t("ifstmt") { if (cond()) s }
    t("ifstmt2") { if (cond()) { s } else { println("x") } }
    t("when") { when { cond() -> o; else -> s } }
    t("run") { run { s } }
    t("let") { s.let { } }
    t("let2") { s.let { println("in") } }
    t("also") { s.also { println("in") } }
    t("apply") { s.apply { } }
    t("with") { with(s) { println("in") } }
    t("elvis") { s ?: "a" }
    t("cast") { s as Any }
    t("is") { println(s is String) }
    t("isAny") { println((s as Any) is Int) }
    t("null") { println(s == null) }
    t("nullTop") { println(top == null) }
    t("nullMember") { println(b.name == null) }
    t("arg") { println(first(s, 3)) }
    t("unread val") { val u = s }
    t("unread valTop") { val u = top }
    t("unread valMember") { val u = b.name }
    t("template") { "$s" }
    t("run2") { run2 { s } }
    t("try") { try { s } finally { println("fin") } }
    t("init") { if (::top.isInitialized) println("yes") else println("no") }
    t("repeat") { repeat(2) { s } }
    t("for") { for (i in 1..2) s }
    t("destr") { val (x, y) = Pair(s, 1); println(y) }
    s = "x"; o = Other(); top = "t"; topOther = Other(); b.name = "n"; b.list = mutableListOf(1)
    s; o; top; topOther; b.name
    println(late { s }); println(late { o })
    t("twice") { twice { s } }
    t("member3") { b.readList() }
    println("$s ${s.length} $top ${b.name}")
}
