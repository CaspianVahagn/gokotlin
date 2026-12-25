// P-540 (ADR-0066): the classes of one Go package as the interfaces of others that they do not import, and defined Go scalars as map keys
import go.example.com.lib.draw.Secret
import go.example.com.lib.draw.Speaker
import go.example.com.lib.draw.Writer2
import go.example.com.lib.draw.say
import go.example.com.lib.far.Visitor
import go.example.com.lib.far.use
import go.example.com.lib.shapes.*
import go.example.com.lib.base.Pen
import go.example.com.lib.base.Speaker as OwnSpeaker

class K(val s: String) : Speaker, OwnSpeaker {
    override fun speak() = s
}

class B2 : Big {
    override fun speak() = "b2"
    override fun set(s: String) {}
}

fun dog(n: String): Dog { val d = Dog(); d.n = n; return d }
fun maybe(b: Boolean): Dog? = if (b) dog("m") else null

fun kind(d: Dog): String = when (d) {
    is Writer2 -> "writer2 " + d.speak()
    else -> "-"
}
fun kindN(d: Dog?): String = when (d) {
    null -> "null"
    is Writer2 -> "writer2"
    else -> "-"
}

val top = dog("top") as Speaker
var topVar: Speaker = dog("tv") as Speaker

class Holder { var s = dog("h") as Speaker }

data class DK(val l: Level, val s: String)
value class VK(val l: Level)
fun <K> tally(xs: List<K>): Map<K, Int> { val r = mutableMapOf<K, Int>(); for (x in xs) r[x] = (r[x] ?: 0) + 1; return r }

fun main() {
    val d = dog("a")
    println(say(d))
    println(say(maybe(false)))
    println(say(maybe(true)))
    println(say(High))
    println(say(K("kotlin")))
    println(say(newBig()))
    println(say(B2()))
    println(use(d))
    println(d.visit(null, null))
    println(d.visit(K("v"), Pen()))
    println(d.find("") == null)
    println(d.find("x")?.name)
    println(d.load("q").name)
    val v: Visitor = d
    println(v.find("") == null)
    println(v.visit(d, d.load("w")))
    d.write("zz".encodeToByteArray())
    println(d.n)
    println(kind(d))
    println(kindN(null) + kindN(d))
    println(top.speak() + topVar.speak() + Holder().s.speak())
    topVar = K("k")
    println(topVar.speak())
    val b = Box<Int>()
    println(say(b))
    val k = Kennel()
    k.dog = d
    println(say(k))
    val s: Secret = Safe()
    println(s.secret())
    var x = d as Speaker
    println(x.speak())
    x = K("2")
    println(x.speak())
    val l = listOf(d as Speaker, High as Speaker)
    println(l.size)
    if (d is Speaker) println("yes")
    if (d !is Speaker) println("no")
    println(maybe(false) is Speaker?)
    println(maybe(false) is Speaker)
    println(maybe(true) !is Speaker)
    println((maybe(false) as? Speaker) == null)
    try { println((maybe(false) as Speaker).speak()) } catch (e: NullPointerException) { println(e.message) }
    println(d.visit(d, d.load("n")))
    println(d.visit(s = null, p = d.find("z")))
    val m = mutableMapOf<Level, String>()
    m[High] = "h"; m[Level(0)] = "l"
    println(m.size); println(m[Low]); println(High in m); println(m.getOrDefault(Level(7), "?"))
    for ((k2, v2) in mapOf(Low to 1)) println("${k2.toInt()} $v2")
    println(mapOf(Low to 1))
    println(m.keys.map { it.toInt() }.sorted())
    println(levels()[High])
    println(named(mapOf(toName("a") to 5)))
    println(listOf(Low, High, Low).groupBy { it }.mapValues { it.value.size }[Low])
    println(listOf("a", "bb").associateBy { Level(it.length) }.keys.size)
    println(setOf(Low, High, Low).size)
    println(toName("x") in setOf(toName("x"), toName("y")))
    val os = mutableSetOf<On>(); os.add(Yes); os.add(Yes); println(os.size)
    val pk = mapOf(Pair(Low, "a") to 1); println(pk[Pair(Low, "a")])
    println(setOf(DK(Low, "a"), DK(Low, "a")).size)
    println(setOf(VK(Low), VK(Low)).size)
    println(tally(listOf(Low, High, Low))[Low])
    println(m == mutableMapOf(Low to "l", High to "h"))
}
