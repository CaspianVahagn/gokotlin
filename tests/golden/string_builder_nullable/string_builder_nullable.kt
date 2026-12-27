// P-718: a `StringBuilder?` is the *strings.Builder, nil being null
class Sb { var b: StringBuilder? = null }
class Late { lateinit var b: StringBuilder }
data class D(val b: Int?)
fun make(n: Int): StringBuilder? = if (n > 0) StringBuilder("n$n") else null
fun len(x: StringBuilder?): Int = x?.length ?: -1
fun take(x: StringBuilder) = x.length
fun <T> id(x: T) = x
fun main() {
    throughGenerics()
    boxesOfTypeParameters()
    val s = Sb()
    println(s.b == null)
    println(s.b != null)
    s.b?.append("x")
    println(s.b)
    println("t=${s.b}")
    println("" + s.b)
    println(s.b.toString())
    println(s.b?.toString())
    s.b = StringBuilder()
    s.b?.append("x")?.append(1)
    s.b!!.append("y")
    println(s.b)
    println("t=${s.b}")
    println("" + s.b)
    println(s.b.toString())
    println(s.b?.length)
    println(len(s.b)); println(len(null)); println(len(make(1))); println(len(make(0)))
    val b = s.b
    if (b != null) { b.append("!"); println(take(b)); println(b?.length); println("$b") }
    var local: StringBuilder? = null
    println(local)
    println("$local")
    val o = local ?: StringBuilder("def")
    println(o)
    if (local == null) local = make(2)
    println(local!!.length)
    println(local)
    local = null
    try { println(local!!.length) } catch (e: NullPointerException) { println("npe") }
    val xs: List<StringBuilder?> = listOf(StringBuilder("a"), null)
    println(xs)
    println(xs.size)
    for (x in xs) println(x?.length)
    println(xs.filterNotNull().joinToString())
    println(xs.joinToString("|"))
    val ml = mutableListOf<StringBuilder?>(); ml.add(null); ml.add(make(3)); println(ml)
    println(ml.firstOrNull()); println(ml.lastOrNull()?.append("z")); println(ml)
    println(id(make(0))); println(id(make(4)))
    println(listOf(make(0), make(1)).indexOf(null))
    println(null as StringBuilder?)
    val d: StringBuilder? = null
    val e = d
    println(e == null)
    println(e === local)
    println(e == local)
    val l = Late()
    try { l.b.append("x") } catch (ex: UninitializedPropertyAccessException) { println("uninit") }
    l.b = StringBuilder("late"); println(l.b); println(l.b.length)
    val any: Any? = make(0); println(any)
    val any2: Any? = make(7); println(any2)
    make(8)?.let { println(it) }
    println(make(0)?.let { it.length } ?: "none")
    println(local?.isEmpty()); println(local?.isNotEmpty() == true)
    println(make(0).orEmpty2())
    local?.apply { append("q") }
    println(local)
    local = make(9)
    local?.apply { append("q") }
    println(local)
    local?.let { it.appendLine("w") }
    println(local?.toString()?.length)
    println(local?.length)
    println(local?.reverse())
    println(local?.get(0))
    println(local!![0])
}
fun StringBuilder?.orEmpty2(): String = this?.toString() ?: "-"
fun <T> first(xs: List<T>): T? = xs.firstOrNull()
fun maybe(n: Int): StringBuilder? { if (n == 0) return null; return StringBuilder("m") }
fun describe(x: Any?) = if (x == null) "none" else "some $x"
fun throughGenerics() {
    val m = mutableMapOf<String, StringBuilder>()
    println(m["a"] == null); println(m["a"]); println(m["a"]?.length)
    m.getOrPut("a") { StringBuilder() }.append("A"); println(m["a"]); println(m)
    val mn = mapOf("k" to maybe(0), "j" to maybe(1)); println(mn["k"]); println(mn["j"]); println("${mn["k"]}${mn["j"]}")
    println(first(listOf<StringBuilder>())); println(first(listOf(StringBuilder("f"))))
    println(describe(maybe(0))); println(describe(maybe(1)))
    val any: Any? = maybe(0); println(any == null); println(any)
    val arr = arrayOf<StringBuilder?>(null, maybe(1)); println(arr[0]); println(arr[1]); println(arr.contentToString())
    println(listOf(maybe(0), maybe(1)))
    println(listOf(maybe(0), maybe(1)).filterNotNull().size)
    println(listOfNotNull(maybe(0), maybe(1)))
    val p = maybe(0) to maybe(1); println(p); println(p.first == null)
    val f: () -> StringBuilder? = { maybe(0) }; println(f()); println(f() ?: "dflt")
    val s = maybe(0); when (s) { null -> println("w-null"); else -> println("w $s") }
    println(s === null); println(s?.toString().orEmpty()); println(s.toString() + "!")
    println(maybe(1)?.append('c')?.append(2.5)?.toString())
}
class G<T>(var v: T? = null)
fun <T> orElse(v: T?, d: T): T = v ?: d
fun boxesOfTypeParameters() {
    println(first(listOf(Regex("a")))); println(first(listOf<Regex>()))
    val g = G<StringBuilder>(); println(g.v); g.v = StringBuilder("g"); println(g.v); println(g.v?.length); g.v = null; println(g.v == null)
    println(orElse(null, StringBuilder("d"))); println(orElse(StringBuilder("e"), StringBuilder("d")))
    println(listOf(StringBuilder("h")).find { true }); println(listOf(StringBuilder("h")).find { false })
    val xs = listOf(StringBuilder("i")); println(xs.getOrNull(0)); println(xs.getOrNull(3)); println(xs.maxByOrNull { it.length })
}
