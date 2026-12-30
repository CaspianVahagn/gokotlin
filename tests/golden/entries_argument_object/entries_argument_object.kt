// P-833 with P-845: objects that read an entry, of the walked map and of another map in an argument of the same call
interface R { fun read(): Int }
fun main() {
    val m = mutableMapOf(1 to 2, 3 to 4)
    val o = mapOf(1 to 100, 5 to 7)
    val rs = mutableListOf<R>()
    val sum = m.entries.fold(o.entries.sumOf { e -> val q = object : R { override fun read() = e.value * e.key }; q.read() }) { acc, e ->
        val r = object : R { override fun read() = e.value }
        rs += r
        m[e.key] = 7
        acc + r.read()
    }
    println("$sum ${rs.map { it.read() }} $m")
    val m2 = mutableMapOf(1 to 2)
    println(m2.entries.fold(o.entries.sumOf { (k, v) -> k * v }) { acc, (k, v) -> m2[k] = 7; val x = object : R { override fun read() = v }; acc + x.read() })
}
