// P-496: the same calls in top-level properties, a class and an object
val r = runCatching { error("x") }.recover { 7 }.getOrNull()
val z = listOf(null, null)
val w = sequenceOf(3, 4).withIndex().map { (i, x) -> i * x }.toList()
val s = mutableSetOf(1)
val q = s.addAll(listOf(1, 2))
val b = listOf(true, false).sorted()
class K { val r = runCatching { error("k") }.map { 1 }.isFailure; val s = mutableSetOf(1); val q = s.addAll(listOf(1)) }
object Ob { val q = mutableSetOf(1).retainAll(listOf(2)); val m = mapOf("a" to null) }
fun main() { println(r); println(z); println(w); println(q); println(s); println(b); println(K().r); println(K().q); println(Ob.q); println(Ob.m); println(Ob.m["a"]) }
