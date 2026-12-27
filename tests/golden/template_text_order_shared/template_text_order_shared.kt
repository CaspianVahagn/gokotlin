// P-692: who else can change a list whose text waits: a lambda, a local function, an object, an alias, a view, a companion that starts. A copy stays as it was
val shared = mutableListOf(1)
object Reg { val seen = mutableListOf(0); init { shared.add(50) }; fun n() = seen.size }
class Comp { companion object { val list = mutableListOf(7).also { shared.add(60) }; val quiet = listOf(3) } }
class Keep(val l: MutableList<Int>) { fun up(): Int { l.add(9); return l.size } }
interface Op { fun run(): Int }
fun call(f: () -> Int): Int = f()
fun id(l: MutableList<Int>) = l
fun pick(b: Boolean) = if (b) 1 else 2
fun captured() {
    val xs = mutableListOf(1); val f = { xs.add(2); xs.size }
    println("$xs ${f()} $xs ${call(f)} $xs ${call { xs.add(3); 7 }} $xs")
    fun loc(): Int { xs.add(4); return 0 }
    println("$xs ${loc()} $xs")
    val op = object : Op { override fun run(): Int { xs.removeAt(0); return xs.size } }
    println("$xs ${op.run()} $xs")
}
fun aliases(b: Boolean) {
    val xs = mutableListOf(1); val ys = xs; println("$xs ${ys.add(2)} $xs ${pick(b)}")
    val k = mutableListOf(1); val keep = Keep(k); println("$k ${keep.up()} $k")
    val z = mutableListOf(1); val w = id(z); println("$z ${w.add(5)} $z")
    val sb = StringBuilder("a"); val t = sb.append("b"); println("$sb ${t.append("c").length} $sb")
    val m = mutableMapOf("a" to 1); val ks = m.keys; println("$m ${m.put("b", ks.size)} $m")
    val e = mutableListOf(mutableListOf(1)); val first = e[0]; println("$e ${first.add(2)} $e")
    val u = mutableListOf(1, 2, 3); val sub = u.subList(0, 2); println("$u ${u.set(0, 9)} $u ${sub.size}")
    val it = mutableListOf(1, 2); val i = it.listIterator(); i.next(); println("$it ${run { i.set(8); 1 }} $it")
    val a = mutableListOf(1); println("$a ${a.addAll(if (b) listOf(2) else listOf(3))} $a")
    val c = mutableListOf(3, 1); println("$c ${c.apply { sort() }} $c ${c.also { q -> q.clear() }.size} $c")
    val d = mutableListOf(1); println("$d ${run { val r = d; r.add(6) }} $d")
    val g = mutableListOf(1); for (n in 0..1) { println("$g ${g.add(n)} ${if (g.size > 2) "big" else "small"} $g") }
}
fun copies(b: Boolean) {
    val xs = mutableListOf(3, 1, 2)
    println("${xs.toList()} ${xs.set(0, 9)} ${xs.toList()} ${xs.add(4)} ${xs.toMutableList()} ${xs.removeAt(0)} ${xs.sorted()} ${if (xs.add(0)) "y" else "n"} ${xs.sortedDescending()}")
    val v = xs.toList(); println("$v ${xs.set(0, 70)} $v ${xs.add(1)} $v")
    val s = xs.sorted(); println("$s ${xs.set(0, 71)} ${pick(b)} $s"); val c = xs.toTypedArray(); println("${c.toList()} ${c.also { it[0] = 5 }.size} ${c.toList()}")
    val f = xs.filter { it > 0 }; println("$f ${xs.set(0, 72)} $f"); println("${"a,b".split(",")} ${xs.add(1)} ${if (b) 1 else 0}")
    val arr = intArrayOf(1, 2); println("${arr.asList()} ${arr.also { it[0] = 5 }.size} ${arr.asList()} ${arr.toList()} ${arr.also { it[0] = 6 }[0]}")
}
fun starts() { println("$shared ${Reg.n()} $shared"); println("$shared ${Comp.list} $shared ${if (Comp.quiet.size > 0) 1 else 0}") }
fun main() { captured(); aliases(true); copies(false); starts() }
