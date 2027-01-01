import kotlin.random.Random
val top = Random
class H { val r = Random; var q: Random = Random(1) }
data class D(val r: Random.Default, val n: Int = 1)
fun give() = Random
fun take(r: Random) = r.nextInt(1)
fun takeD(r: Random.Default) = r.nextInt(1)
inline fun inl(r: Random = Random): Int = r.nextInt(1)
fun <T> id(x: T): T = x
fun kind(x: Any?): String = when (x) { null -> "null"; is Random.Default -> "default"; is Random -> "random"; else -> "other" }
fun main() {
    val p = Random
    println("a " + p.nextInt(1) + p.nextInt(0, 1) + p.nextLong(1L) + take(p) + takeD(p) + inl(p))
    val l = listOf(Random)
    println("b " + l.size + l[0].nextInt(1) + (l[0] === Random) + l.contains(Random))
    println("c " + top.nextInt(1) + H().r.nextInt(1) + give().nextInt(1) + D(Random).r.nextInt(1))
    println("d " + (D(Random) == D(p)) + (p == Random) + (p === top))
    val m = mutableListOf<Random>(Random, Random(2))
    m += p
    println("e " + m.size + (m[1] == p) + (m[2] == p))
    println("f " + kind(Random) + kind(Random(1)) + kind("x") + kind(null) + kind(p))
    val a: Any = p
    println("g " + (a is Random) + (a is Random.Default) + (a !is Random.Default) + (Random(3) is Random.Default))
    if (a is Random.Default) println("h " + a.nextInt(1))
    val o: Random.Default? = if (p.nextInt(1) == 0) null else Random
    println("i " + (o == null) + o?.nextInt(1))
    val o2: Random.Default? = p
    println("j " + (o2 == null) + o2?.nextInt(1))
    println("k " + id(p).nextInt(1) + id(Random).nextInt(1))
    val rs: List<Random> = l
    println("l " + rs.first().nextInt(1))
    val (x, y) = Random to 2
    println("m " + x.nextInt(1) + y)
    println("n " + setOf(Random, p).size + mapOf(Random to 1)[p])
    val f = { Random }
    println("o " + f().nextInt(1) + listOf(7).random(p) + listOf(7).shuffled(p))
    val g: (Int) -> Int = { p.nextInt(it) }
    println("p " + g(1) + with(p) { nextInt(1) } + p.let { it.nextInt(1) })
    var v = p
    v = Random
    println("q " + v.nextInt(1))
    val b = if (v === p) Random else Random(4)
    println("r " + b.nextInt(1) + arrayOf(Random).size + listOf(1, 2).map { Random }.size)
    val s = Random.Default
    println("s " + s.nextInt(1))
    val lz = lazy { Random }
    println("t " + lz.value.nextInt(1))
}
