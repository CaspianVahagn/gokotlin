// P-832: `xs.mapNotNull { null }` is a `List<Nothing>`, an empty list that is a list of every type
val top = listOf(1).mapNotNull { null }

class P {
    val p = listOf(1).mapNotNull { null }
    val q: List<Int> = top
}

class Many<T>(val vs: List<T>, val d: T)

fun nothing(): List<Nothing> = emptyList()
fun take(xs: List<String>): String = xs.toString() + xs.size
fun <T> two(xs: List<T>, x: T): String = xs.toString() + x
fun <T> size(xs: List<T>): Int = xs.size
fun va(vararg xs: List<String>): Int = xs.size
fun iter(c: Iterable<Any?>): String { var s = ""; for (x in c) s += x; return "$s." }
inline fun firstOr(xs: List<String>, d: String): String = if (xs.isEmpty()) d else xs[0].uppercase()
fun early(xs: List<Int>): String { val r = xs.map { return "left $it" }; return r.toString() }
fun orElse(): String = top.firstOrNull() ?: "none"
fun orNull(): String? = top.firstOrNull()
fun nullsOrElse(ns: List<Nothing?>): String { val s: String? = ns[0]; return s ?: ns.firstOrNull() ?: "nulls" }
fun branch(x: Int): Int = if (x > 0) top.first() else 5

fun t(name: String, f: () -> String) = println("$name: " + try { f() } catch (e: NoSuchElementException) { "no element" } catch (e: IndexOutOfBoundsException) { "no index" } catch (e: IllegalStateException) { "state" })

fun main() {
    println(listOf(1, 2).mapNotNull { null })
    val e = listOf(1, 2).mapNotNull { println("at $it"); null }
    println(e)
    t("top and members") { "$top${P().p}${P().q}${nothing()}" }
    t("argument") { take(e) + size(e) + two(e, "s") + two(e, 1) + va(e, listOf("a")) + iter(e) + Many(e, "s").vs }
    t("inline argument") { firstOr(e, "d") }
    t("typed variable") { val s: List<String> = e; val n: List<Int>? = e; var w = listOf("a"); w = e; "$s$n$w" }
    t("with another list") { "${e + listOf("a")}${listOf("a") + e}${listOf(e, listOf(1))}${listOf(listOf(1), e).flatten()}" }
    t("branches") { val w = when (e.size) { 0 -> e; else -> listOf(1) }; "$w${if (e.size > 0) e else listOf("b")}" }
    t("nullable") { val q = if (e.isEmpty()) e else null; "${q ?: listOf("a")}${q.orEmpty()}$q" }
    t("stored") { val m = mutableMapOf("k" to listOf("a")); m["k"] = e; val l = mutableListOf("a"); l.addAll(e); l += e; "$m$l" }
    t("pair") { val p: Pair<List<String>, Int> = e to 1; "$p" }
    t("equality") { "${e == listOf<Int>()}${listOf<Int>() == e}${e == top}${e != listOf("a")}" }
    t("inlined functions") { "${e.map { 1 }}${e.filter { true }}${e.fold(0) { a, _ -> a + 1 }}${e.joinToString()}${e.sumOf { 1 }}${e.zip(listOf(1))}" }
    t("loop") { var n = 0; for (x in e) n++; for ((i, x) in e.withIndex()) n++; "$n" }
    t("or else") { (e.firstOrNull() ?: "none") + (e.lastOrNull() ?: "none") + e.getOrNull(3) + e.singleOrNull() }
    t("compared with null") { "${e.firstOrNull() == null}${if (e.lastOrNull() != null) 1 else 2}${listOf(1).mapNotNull { null }.firstOrNull() ?: "z"}" }
    t("a list of nulls") { val ns = listOf(null, null); val r = ns.firstOrNull() ?: "none"; r + (ns.firstOrNull() == null) }
    t("not read") { val u = listOf(1, 2).mapNotNull { null }; val w = listOf(1, 2).filter { it > 1 }; "ok" }
    t("not read, throws") { val d = listOf(1).map { error("m") }; "no" }
    t("not read, copied") { val r = listOf(1).mapNotNull { null }.reversed(); val m = listOf(1).mapNotNull { null }.map { 1 }; "ok" }
    t("results") { orElse() + orNull() + nullsOrElse(listOf(null)) + branch(0) }
    t("first") { e.first(); "never" }
    t("index") { val x: String = e[0]; "never $x" }
    t("early return") { early(listOf(5)) + early(listOf()) }
    t("lambda that throws") { listOf(1).map { error("x") }.toString() }
    t("nested") { listOf(1).flatMap { listOf(2).mapNotNull { null } }.toString() + listOf(1).mapIndexedNotNull { _, _ -> null } }
    t("other receivers") { "${setOf(1).mapNotNull { null }}${mapOf(1 to 2).mapNotNull { null }}${arrayOf(1).mapNotNull { null }}${"ab".mapNotNull { null }}" }
}
