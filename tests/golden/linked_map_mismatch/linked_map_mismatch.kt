// P-506 (ADR-0060): a linked map or set is no Map or Set: every implicit conversion names the copy
fun take(m: Map<String, Int>) {}
fun takeM(m: MutableMap<String, Int>) {}
fun takeS(s: Set<Int>) {}
fun takeC(s: Collection<Int>) {}
fun <M : MutableMap<String, Int>> bound(m: M): M = m
fun ret(): Map<String, Int> = linkedMapOf("a" to 1)
fun retS(): Set<Int>? = linkedSetOf(1)
class H(var m: MutableMap<String, Int>)
fun main() {
    val a: MutableMap<String, Int> = LinkedHashMap()
    val b: Map<String, Int> = linkedMapOf("a" to 1)
    val l = linkedMapOf("a" to 1)
    val s = linkedSetOf(1)
    take(l); takeM(l); takeS(s); takeC(s); bound(l)
    H(l).m = l
    val k: Set<String> = l.keys
    val v: Collection<Int> = l.values
    val e: List<Map.Entry<String, Int>> = l.entries
    val back: LinkedHashMap<String, Int> = mutableMapOf("a" to 1)
    val backS: LinkedHashSet<Int> = mutableSetOf(1)
    val lst: List<Int> = s
    var x: MutableSet<Int>? = null
    x = s
    println(x)
}
