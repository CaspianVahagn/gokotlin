// P-447 (MQ-006): `Dot?` of an object is the pointer of its type, nil for null: `as?`, reified type arguments, fields, results, lists, maps
sealed class Shape { open fun name(): String = "shape" }
class Circle(val r: Int) : Shape()
object Dot : Shape() { val size = 1; override fun name(): String = "dot" }
data object Origin : Shape()
interface Tag { fun tag(): String }
object Red : Tag { override fun tag() = "red" }
object Plain { var n = 0; fun bump(): Int { n++; return n } }
class Holder(var dot: Dot?, val plain: Plain? = null) { companion object { val K = 5 } }
inline fun <reified T : Shape> expectShape(s: Shape): T = s as? T ?: error("wrong")
inline fun <reified T> firstOf(xs: List<Any>): T? { for (x in xs) if (x is T) return x; return null }
fun find(b: Boolean): Dot? = if (b) Dot else null
fun <T : Any> opt(x: T, b: Boolean): T? = if (b) x else null
fun desc(d: Dot?): String = when (d) { null -> "none"; else -> d.name() + d.size }
fun main() {
    val d: Shape = Dot
    val maybe: Dot? = d as? Dot
    println(maybe != null); println(maybe === Dot); println(maybe == Dot); println(maybe?.name())
    val c: Shape = Circle(1)
    val no: Dot? = c as? Dot
    println(no == null); println(no?.size ?: -1); println(desc(no)); println(desc(maybe))
    println(expectShape<Dot>(d).name()); println(expectShape<Circle>(c).r)
    println(runCatching { expectShape<Dot>(c) }.isFailure)
    println(firstOf<Dot>(listOf(1, Dot))?.size); println(firstOf<Origin>(listOf(1, Dot))); println(firstOf<Origin>(listOf(1, Origin)))
    var x: Dot? = null
    println(x == null); x = Dot; println(x.size); x = find(false); println(x?.size); println(find(true)!!.name())
    val h = Holder(null); println(h.dot == null); h.dot = Dot; println(h.dot?.name()); println(h.plain?.bump())
    val h2 = Holder(Dot, Plain); println(h2.plain?.bump()); println(Plain.n)
    val t: Tag? = Red; val r = t as? Red; println(r?.tag()); val a: Any? = null; println(a as? Red); val rn: Red? = a as Red?; println(rn == null)
    println(opt(Dot, true)?.name()); println(opt(Dot, false)?.name())
    val xs: List<Dot?> = listOf(Dot, null); println(xs.size); println(xs.count { it == null }); println(xs.mapNotNull { it }.size)
    val o: Origin? = d as? Origin; println(o); val s: Shape? = maybe; println(s?.name())
    val m = mapOf<String, Dot?>("a" to Dot, "b" to null); println(m["a"]?.size); println(m["c"] == null)
    val any: Any? = maybe; println(any is Dot); val anyNo: Any? = no; println(anyNo == null); println(anyNo is Dot?)
    println("$o $rn")
}
