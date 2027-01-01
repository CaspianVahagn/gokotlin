// P-875: an index that is always inside an array of a constant size leaves the companion a package variable; any other starts it at its first use
class T { companion object {
    val lower = BooleanArray(256).also { t -> for (c in 'a'..'z') t[c.code] = true }
    val d = IntArray(128).apply { for (i in 0 until 10) this[48 + i] = i; for (i in indices) if (i > 100) this[i] = 1 }
    val down = IntArray(4).also { for (i in 3 downTo 0) it[i] = it[3 - i] + i }
} }
class Over { companion object { val t = IntArray(4).also { for (i in 0..4) it[i] = i } } }
class Under { companion object { val t = IntArray(4).also { for (i in 0 until 4) it[i - 1] = i } } }
class Var { companion object { val t = IntArray(4).also { var n = 0; while (n < 5) { it[n] = n; n++ } } } }
class Lst { companion object { val t = listOf(1, 2)[2] } }
class Fst { companion object { val t = emptyList<Int>().first() } }
class Div { companion object { val zero = listOf<Int>().size; val t = 4 / zero } }
class Cst { companion object { val a: Any = "s"; val t = a as Int } }
class Num { companion object { val t = "x1".toInt() } }
class Nul { companion object { val n: String? = null; val t = n!! } }
class Req { companion object { val k = listOf(1).size; val t = k.also { require(it == 2) { "two" } } } }
class Neg { companion object { val n = -listOf(1).size; val t = IntArray(n) } }
class Rgx { companion object { val s = listOf("(").joinToString(); val t = Regex(s) } }
class Chk { companion object { val t: String = checkNotNull(mapOf("a" to "b")["c"]) { "no c" } } }
class Map { companion object { val t = mapOf("a" to 1).getValue("b") } }
class Enm { companion object { val t = M.valueOf("Q") } }
enum class M { A }
class Seq { companion object { val t = sequenceOf(1, 2).map { if (it == 2) error("two") else it }.toList() } }
class Lm { companion object { val f: (Int) -> Int = { error("late") }; val t = listOf(1).map(f) } }
class Ok { companion object { val f: (Int) -> Int = { error("late") }; val t = listOf(1) } }
fun first(name: String, f: () -> Any?) {
    try { println("$name ${f()}") } catch (e: ExceptionInInitializerError) { println("$name EIIE ${e.cause != null}") }
    try { println("$name ${f()}") } catch (e: NoClassDefFoundError) { println("$name ${e.message}") }
}
fun main() {
    println(T.lower[97]); println(T.lower[96]); println(T.d[50]); println(T.d[101]); println(T.down.toList())
    println("start")
    first("Over") { Over.t.size }; first("Under") { Under.t.size }; first("Var") { Var.t.size }; first("Fst") { Fst.t }
    first("Lst") { Lst.t }; first("Div") { Div.t }; first("Nul") { Nul.t }; first("Req") { Req.t }; first("Neg") { Neg.t.size }
    first("Chk") { Chk.t }; first("Map") { Map.t }; first("Seq") { Seq.t }; first("Lm") { Lm.t }; first("Ok") { Ok.t }
    try { Num.t } catch (e: Throwable) { println(e.cause is NumberFormatException) }
    try { Cst.t } catch (e: Throwable) { println(e.cause is ClassCastException) }
    try { Rgx.t } catch (e: Throwable) { println(e.cause is IllegalArgumentException) }
    try { Enm.t } catch (e: Throwable) { println(e.cause is IllegalArgumentException) }
}
