// P-877: a random index of an `ArrayDeque`, whose size is a call in Go: `Random` stands in a temporary
import kotlin.random.Random
fun f(): Int { println("f"); return 3 }
fun main() {
    val d = ArrayDeque(listOf(1, 2)); val r = d.indices.random(); println(r in d.indices); println(d.indices.random() < 2)
    println(d.indices.random() in d.indices); println(d[d.indices.random()] > 0); println(d.indices.randomOrNull() != null); println(ArrayDeque<Int>().indices.randomOrNull())
    println(ArrayDeque(listOf(1)).indices.random(Random(3))); println((0..f()).random() < 4); println((f()..f()).random()); println(listOf(f()).indices.random())
    val q: Random = Random; println(q.nextInt(1)); println(if (d.isEmpty()) Random(1).nextInt(1) else Random.nextInt(1))
    try { ArrayDeque<Int>().indices.random() } catch (e: NoSuchElementException) { println("none") }
}
