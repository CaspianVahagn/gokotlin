// P-662: ==, !=, toString(), hashCode(), equals() of the value Unit, and arrays of it.

fun <T> run2(f: () -> T): T = f()
fun eff(): Unit { println("eff") }
fun u(x: Unit): Unit = x
class K { fun a() {} }
fun main() {
    val m = listOf(1).map { println(it) }
    println(m[0] == Unit); println(m[0] != Unit); println(Unit == Unit); println(m[0] === Unit)
    println(m[0].toString()); println(Unit.toString()); println(eff().toString()); println(eff() == Unit); println(Unit == eff())
    println(eff() == eff()); println(m[0].equals(Unit)); println(m[0].equals(3))
    println(m[0].hashCode() == Unit.hashCode()); println(eff().hashCode() == m[0].hashCode())
    val a = arrayOf(Unit); println(a.size); println(a[0]); a[0] = eff(); println(a.contentToString())
    val b = arrayOf(Unit, eff()); println(b.size); for (x in b) println(x)
    val c = Array(2) { println("i$it") }; println(c.size); println(c.toList()); println(a.contentEquals(arrayOf(Unit)))
    println(emptyArray<Unit>().size); println(b.map { 1 }); println(b.contains(Unit)); println(b.indexOf(Unit))
    val any: Any = Unit; println(any == Unit); println(Unit == any); val five: Any = 5; println(five == Unit)
    val na: Any? = null; println(na == Unit)
    if (run2 { println("x") } == Unit) println("same")
    println(m == listOf(Unit)); println(m.contains(Unit)); println(m.indexOf(Unit)); println(Unit in m)
    println(u(Unit)); println(u(eff())); u(eff()); println(m[0].let { "$it" }); println(m.first() == m.last())
    when (m[0]) { Unit -> println("w"); else -> println("no") }
    println("${eff()}" + Unit); println(maxOf(1, 2))
    println(m.hashCode() == listOf(Unit).hashCode()); println(m.toString())
    val p = Pair(eff(), 1); println(p); println(p.first == Unit); println(p == Pair(Unit, 1)); println(p.first.toString())
    try { println(m[5] == Unit) } catch (e: IndexOutOfBoundsException) { println("oob") }
}
