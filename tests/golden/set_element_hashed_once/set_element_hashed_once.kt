// P-867: an element that is added to a set is asked for its `hashCode` once.
var n = 0
class K(val v: Int) { override fun hashCode(): Int { n++; return v }
 override fun equals(other: Any?) = other is K && other.v == v }
fun c(s: String) { println("$s $n"); n = 0 }
fun main() {
    val a = K(1); val b = K(2); val d = K(1)
    val s1 = mutableSetOf(a); c("mutableSetOf1 ${s1.size}")
    val s2 = mutableSetOf(a, b); c("mutableSetOf2 ${s2.size}")
    val s3 = mutableSetOf(a, b, d); c("mutableSetOf3 ${s3.size}")
    val s5 = setOf(a, b, d); c("setOf3 ${s5.size}")
    val s6 = hashSetOf(a, b); c("hashSetOf ${s6.size}")
    val s7 = linkedSetOf(a, b); c("linkedSetOf ${s7.size}")
    val m2 = mapOf(a to 1, b to 2); c("mapOf2 ${m2.size}")
    val m3 = mutableMapOf(a to 1); c("mutableMapOf1 ${m3.size}")
    val m4 = hashMapOf(a to 1, d to 2); c("hashMapOf ${m4.size}")
    val m5 = linkedMapOf(a to 1); c("linkedMapOf ${m5.size}")
    s1.add(b); c("add"); s1 += d; c("plusAssign"); s1.remove(b); c("remove"); a in s1; c("in")
    m3[b] = 2; c("set"); m3[b]; c("get"); m3.remove(b); c("mremove")
    val l = listOf(a, b, d); l.toSet(); c("toSet"); l.toMutableSet(); c("toMutableSet"); l.toHashSet(); c("toHashSet")
    s1.addAll(l); c("addAll"); val e = emptySet<K>() + a; c("plus"); val u = mutableSetOf<K>().apply { add(a) }; c("apply ${e.size} ${u.size}")
    val sb = buildSet { add(a); add(d) }; c("buildSet ${sb.size}")
}
