// P-506: linked maps and sets that change: removal by an iterator, live views, writes while walking, empty ones, null keys and values; the output is the one of JVM Kotlin
data class K(val a: List<Int>)
fun main() {
    // a long queue: put at the end, removed at the front (LRU)
    val lru = linkedMapOf<Int, Int>()
    for (i in 0 until 5000) { lru[i % 700] = i; if (lru.size > 100) { val eldest = lru.keys.first(); lru.remove(eldest) }; if (i % 7 == 0) lru.remove(i % 700 - 3) }
    println(lru.keys.take(10)); println(lru.size); println(lru.values.sum())
    val h = linkedMapOf<K, Int>()
    for (i in 0 until 900) { h[K(listOf(i % 200))] = i; if (h.size > 50) h.remove(h.keys.first()); if (i % 5 == 0) h.remove(K(listOf(i % 200 - 2))) }
    println(h.keys.map { it.a[0] }.take(12)); println(h.size)
    // removal by an iterator over many, with compaction on the way
    val m = linkedMapOf<Int, String>(); for (i in 99 downTo 0) m[i] = "v$i"
    val it = m.keys.iterator(); while (it.hasNext()) { if (it.next() % 10 != 0) it.remove() }
    println(m)
    try { it.next() } catch (e: NoSuchElementException) { println("end") }
    val s = linkedSetOf<Int>(); for (i in 0..99) s.add(99 - i)
    val si = s.iterator(); while (si.hasNext()) { if (si.next() % 9 != 0) si.remove() }; println(s)
    try { si.remove(); println("removed ${s.size}") } catch (e: IllegalStateException) { println("ISE") }
    val fresh = linkedSetOf(1).iterator(); try { fresh.remove() } catch (e: IllegalStateException) { println("ISE2") }
    println(m.values.removeAll { it.length == 2 }); println(m); println(m.values.retainAll { it != "v50" }); println(m); println(m.keys.removeAll(listOf(90, 80))); println(m); println(m.entries.removeAll { it.key == 70 }); println(m); println(m.keys.retainAll(setOf(60, 40, 7))); println(m); println(m.values.removeAll(listOf("nope"))); m.values.clear(); println(m)
    val views = linkedMapOf("a" to 1); val ks = views.keys; val vs = views.values; val es = views.entries
    views.clear(); println("$ks $vs $es ${ks.isEmpty()} ${vs.isEmpty()} ${ks.size}"); views["b"] = 2; println("$ks $vs $es"); println("b" in ks); println(2 in vs); println(ks.contains("a"))
    try { ks.add("x") } catch (e: UnsupportedOperationException) { println("UOE") }
    println(ks.remove("zz")); println(ks.remove("b")); println(views)
    // writes to an existing key while walking
    val w = linkedMapOf("x" to 1, "y" to 2, "z" to 3); for ((k, v) in w) w[k] = v * 2; println(w); for (k in w.keys) w[k] = w[k]!! + 1; println(w)
    w.remove("x"); w["x"] = 0; println(w.keys); w["y"] = 9; println(w)
    val e = linkedMapOf<String, Int>(); println(e); println(e.keys.firstOrNull()); println(e.entries.firstOrNull()); println(e.values.toList()); for ((a, b) in e) println("never"); try { println(e.keys.first()) } catch (x: NoSuchElementException) { println("NSEE") }; try { e.getValue("q") } catch (x: NoSuchElementException) { println(x.message) }
    println(linkedSetOf<String>()); println(linkedSetOf<Int>().firstOrNull()); try { linkedSetOf<Int>().first() } catch (x: NoSuchElementException) { println("NSEE") }
    try { LinkedHashMap<Int, Int>(-1) } catch (x: IllegalArgumentException) { println(x.message) }
    try { LinkedHashSet<Int>(-5) } catch (x: IllegalArgumentException) { println(x.message) }
    val c = LinkedHashMap(linkedMapOf(3 to "c", 1 to "a")); c[2] = "b"; println(c); val cs = LinkedHashSet(linkedSetOf(3, 1)); cs.add(0); println(cs); println(LinkedHashSet(c.keys)); println(LinkedHashMap(mapOf(1 to 1)))
    val nv = linkedMapOf<String, Int?>("a" to null, "b" to 1); println(nv["a"]); println(nv.containsKey("a")); println(nv.getOrPut("a") { 5 }); println(nv); println(nv.remove("b")); println(nv.putIfAbsent("a", 6)); println(nv.putIfAbsent("c", null)); println(nv); println(nv.getOrDefault("c", 1)); println(nv.getOrElse("c") { 2 }); println(nv.containsValue(null)); println(nv.values.toList())
    val nl = linkedMapOf<String, List<Int>?>("a" to null, "b" to listOf()); println(nl); println(nl["a"]); println(nl["b"]); println(nl == mapOf("a" to null, "b" to emptyList<Int>())); println(nl == mapOf("a" to emptyList<Int>(), "b" to null))
    val x: Int? = 1; val ss = linkedSetOf(1, 2); println(x in ss); println(ss.contains(x)); val sm = linkedMapOf(1 to "a"); println(sm[x]); println(sm.containsKey(x)); val nx: Int? = null; println(nx in ss); println(sm[nx]); println(ss.remove(x)); println(ss); println(sm.remove(nx))
     val cc = linkedMapOf<Char, Int>(); for (ch in "hello world") cc[ch] = (cc[ch] ?: 0) + 1; println(cc)
    val r = if (cc.size > 3 && cc.remove('h') != null) "had" else "no"; println(r); val z = cc.put('q', 1) ?: -1; println(z); println(cc.remove('q')?.plus(1)); if (ss.add(4) && !ss.add(4)) println("added"); while (ss.remove(4)) println("gone")
    println(linkedMapOf(1.5 to "a", -0.0 to "b", 0.0 to "c")[0.0]); println(linkedMapOf<Double, Int>(Double.NaN to 1)[Double.NaN]); println(linkedMapOf(listOf(1, 2) to 1)[listOf(1, 2)]); println(linkedMapOf((1 to 2) to 3)[1 to 2]); println(linkedMapOf<Any, Int>("a" to 1, 2 to 3)[2]); println(linkedSetOf<Any?>(null, 1, "1", 1))
    println(linkedMapOf(1L to 1)[1L]); println(linkedMapOf(true to 1, false to 0)); println(linkedMapOf(1.toByte() to 1)); println(linkedSetOf<Long?>(1L, null).contains(1L))
}
