// P-772: what gives a Set of the entries of a map on the JVM gives that set: each entry once, equal by key and value
fun p0(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + m.entries.first()
    println("0 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p1(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + n.entries.first { it.key == "a" }
    println("1 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p2(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + n.entries
    println("2 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p3(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + m.entries
    println("3 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p4(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + n.entries.toList()
    println("4 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p5(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + n.entries.toList().toTypedArray()
    println("5 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p6(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries + n.entries.asSequence()
    println("6 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p7(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries.plusElement(n.entries.first { it.key == "a" })
    println("7 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p8(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - n.entries.first { it.key == "a" }
    println("8 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p9(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - n.entries.first { it.key == "b" }
    println("9 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p10(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - n.entries
    println("10 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p11(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - m.entries
    println("11 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p12(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - n.entries.toList()
    println("12 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p13(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - n.entries.toList().toTypedArray()
    println("13 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p14(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries - n.entries.asSequence()
    println("14 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p15(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries.minusElement(m.entries.first { it.key == "a" })
    println("15 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p16(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries union n.entries
    println("16 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p17(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries intersect n.entries
    println("17 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p18(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries subtract n.entries
    println("18 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p19(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries union n.entries.toList()
    println("19 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p20(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries intersect n.entries.toList()
    println("20 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p21(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries subtract n.entries.toList()
    println("21 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p22(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries.distinctBy { it.key }
    println("22 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p23(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries.toList()
    println("23 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p24(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries.toMutableList()
    println("24 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p25(m: Map<String, Int>, n: Map<String, Int>) {
    val r = m.entries.filter { it.value > 0 }
    println("25 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p26(m: Map<String, Int>, n: Map<String, Int>) {
    val r = (m.entries + n.entries) + (n.entries + m.entries)
    println("26 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p27(m: Map<String, Int>, n: Map<String, Int>) {
    val r = (m.entries + n.entries) - n.entries
    println("27 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p28(m: Map<String, Int>, n: Map<String, Int>) {
    val r = (m.entries + n.entries).filter { it.value > 1 }
    println("28 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun p29(m: Map<String, Int>, n: Map<String, Int>) {
    val r = (m.entries + n.entries).sortedBy { it.value }
    println("29 " + r.map { "${it.key}=${it.value}" }.sorted() + " " + r.size + " " + (r == m.entries))
}
fun main() {
    val m = mapOf("a" to 1, "b" to 2)
    val n = mapOf("a" to 3, "b" to 2)
    p0(m, n)
    p1(m, n)
    p2(m, n)
    p3(m, n)
    p4(m, n)
    p5(m, n)
    p6(m, n)
    p7(m, n)
    p8(m, n)
    p9(m, n)
    p10(m, n)
    p11(m, n)
    p12(m, n)
    p13(m, n)
    p14(m, n)
    p15(m, n)
    p16(m, n)
    p17(m, n)
    p18(m, n)
    p19(m, n)
    p20(m, n)
    p21(m, n)
    p22(m, n)
    p23(m, n)
    p24(m, n)
    p25(m, n)
    p26(m, n)
    p27(m, n)
    p28(m, n)
    p29(m, n)
    val u = m.entries + n.entries
    val w = n.entries + m.entries
    println(u == w)
    println(w == u)
    println(u.hashCode() == w.hashCode())
    println(u == m.entries + n.entries + u)
    println(u == n.entries + n.entries)
    println(u != w)
    val dup = m.entries + n.entries
    val other = mapOf("a" to 1, "c" to 5, "b" to 2).entries
    println(dup == other)
    println(other == dup)
    println(u.size == 3 && u.contains(m.entries.first()))
    println(u.containsAll(n.entries))
    var s = m.entries
    s += n.entries
    println(s.size)
    s += n.entries.first()
    println(s.size)
    s -= n.entries
    println(s.map { it.key + it.value })
    s -= m.entries.first { it.key == "a" }
    println(s.size)
    println(s == mapOf<String, Int>().entries)
    var c: Collection<Map.Entry<String, Int>> = m.entries
    c = c + m.entries
    println(c.size)
    c += m.entries.first()
    println(c.size)
    val it: Iterable<Map.Entry<String, Int>> = m.entries
    println((it + m.entries).size)
    val l: List<Map.Entry<String, Int>> = m.entries.toList()
    println((l + m.entries).size)
    println((m.entries + l).size)
    println((l - m.entries).size)
}
