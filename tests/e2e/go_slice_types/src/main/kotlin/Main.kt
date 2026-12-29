// P-799: a defined Go slice type made from a Kotlin list, for every kind of element that Kotlin holds in its own way (local Go module kinds).
import go.example.com.kinds.*
import go.io.eof
import go.io.errClosedPipe

class Sq(val side: Int) : Shape { override fun area(): Int = side * side }

class Conn {
    private val out = Chunks()
    var names = Names()
    fun send(b: ByteArray) { out.add(b) }
    fun next(): ByteArray { out.add("n".encodeToByteArray()); return "last".encodeToByteArray() }
    fun both() { out.add(next()) }
    fun count() = out.size
    fun texts() = out.toList().map { it.decodeToString() }
}

val top = Names(listOf("top"))
val built = Names(listOf("b1")).apply { add("b2"); add("b3") }
fun mutable(): MutableList<String> = mutableListOf("m1", "m2")
fun <T> id(x: T): T = x
fun count(n: Names): Int = n.size

fun main() {
    val xs = listOf("a", "b")
    val n = Names(xs)
    n.upper()
    println("$xs ${n.toList()} ${n.join("-")}")
    val ml = mutableListOf("x", "y")
    val m = Names(ml)
    ml[0] = "changed"; ml.add("z")
    m.add("w")
    println("$ml ${m.toList()}")
    println(Names(listOf("l1", "l2")).join(","))
    println(Names(emptyList()).isNil())
    println(Names(listOf<String>().filter { it == "q" }).isNil())
    println(Names(xs.map { it + it }).join(","))
    println(Names(xs.toList()).join(","))
    println(Names(mutable()).join(","))
    println(Names(ml).join(","))
    val d = Names(xs); d.drop(); println("${d.toList()} $xs ${d.size} ${d.isEmpty()}")
    val back = n.toList(); n.upper(); n[0] = "zero"; println("$back ${n[0]}")
    println(Codes(listOf(1u, 2u, 3u)).sum())
    val c = Codes(); c.add(7u); println("${c.toList()} ${c.sum()} ${c.size}")
    val pt = Point(); pt.x = 1; pt.y = 2
    val path = Path(listOf(pt)); path.add(pt); pt.x = 9
    println("${path.text()} ${path.toList().map { it.x }}")
    val refs = Refs(listOf(pt)); refs.shift(); println("${pt.x} ${refs.toList()[0].x}")
    val e = Errs(listOf(eof, errClosedPipe)); e.add(eof)
    println(e.joined().replace("\n", "|") + " " + e.toList().size)
    val shapes = Shapes(listOf(Sq(2), Sq(3))); shapes.add(Sq(1)); println(shapes.total())
    val sqs: List<Sq> = listOf(Sq(4)); println(Shapes(sqs).total())
    val bytes = "raw".encodeToByteArray()
    val raw = Raw(bytes); bytes[0] = 'R'.code.toByte()
    println("${raw.text()} ${raw.size} ${raw.toByteArray().decodeToString()}")
    val k = raw.toByteArray(); k[0] = 0; println(raw.text())
    println(Raw("t".encodeToByteArray()).text() + Raw(byteArrayOf(65, 66)).text())
    val one = "one".encodeToByteArray()
    val src = listOf(one, "two".encodeToByteArray())
    val ch = Chunks(src)
    ch.fill(120u)
    println(src.map { it.decodeToString() })
    ch.clear()
    println("${ch.size} ${src.map { it.size }}")
    val h = Hooks(listOf({ s -> println("hook $s"); null }))
    h.add { s -> if (s == "bad") throw IllegalStateException("no") else null }
    h.run("ok")
    println(h.runResult("bad").isFailure)
    val s = Set(listOf(1, 2)); s.add(3); println("${s.has(3)} ${s.has(4)} ${s.toList()}")
    println(Any(listOf(1, "x", null, 2.0)).show())
    val conn = Conn(); conn.send("s".encodeToByteArray()); conn.both(); println("${conn.count()} ${conn.texts()}")
    conn.names.add("p"); conn.names.add("q"); println(conn.names.toList())
    top.add("more"); println(top.join("+"))
    val holder = Holder(); holder.out.add("hh".encodeToByteArray()); holder.out = Chunks(listOf(one)); holder.out.add(one)
    val (again, total) = total(holder.out); println("$total ${again.size}")
    val col = Names(); xs.forEach { col.add(it) }; for (x in xs) col.add(x); println(col.toList())
    val ap = Names().apply { add("in"); add("apply") }; println(ap.toList())
    ap.apply { add("later") }; with(ap) { add("with") }; println(ap.toList())
    var v = Names(xs); v.add("v"); v = Names(listOf("new")); v.add("v2"); println(v.toList())
    val opt: Names? = if (xs.size > 1) Names(xs) else null; println(opt?.join("/") ?: "none")
    println(count(Names(xs)) + count(id(Names(xs))))
    val a: kotlin.Any = Names(xs); println(a is Names); println((a as Names).join("."))
    val lst = listOf(Names(xs), Names()); println(lst.map { it.size })
    var i = 0
    val order = Names(); order.add("${i++}"); order.add("${i++}"); println("${order.toList()} $i")
    val f = Names(); fun g(): String { f.add("inner"); return "outer" }; f.add(g()); println(f.toList())
    println(listOf(conn.count(), conn.next().size, conn.count()))
    val pop = Names(xs); pop.add(pop.pop() + "!"); pop.add(pop.pop() + "?"); println(pop.toList())
    println(built.toList())
    println(xs)
    // P-816: the value behind a smart cast, `!!`, `?.` and in a scope function is the variable or property itself
    var box: Names? = Names(listOf("a", "b", "c"))
    box?.drop(); println("${box!!.pop()} ${box.toList()}")
    with(conn) { names.apply { add("p"); add("q"); add("r"); drop() }; println("${names.pop()} ${names.toList()}") }
    conn.names.let { it.add(it.pop() + it.pop()); println(it.size) }
}
