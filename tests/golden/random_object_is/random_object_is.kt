import kotlin.random.Random
class K { override fun equals(other: Any?): Boolean { println("equals"); return true }; override fun hashCode() = 1 }
fun kind(x: Any?) = x is Random.Default
fun nn(x: Any?) = x !is Random.Default
fun make(): Any { println("make"); return K() }
fun main() {
    println(kind(K()))
    println(nn(K()))
    println(make() is Random.Default)
    println(kind(null))
    println(kind(3))
    println(kind(listOf(Random)))
    val r: Random = Random(1)
    println(r is Random.Default)
    val n: Random? = null
    println(n is Random.Default)
    when (val x: Any = Random) { is String -> println("s"); is Random.Default -> println(x.nextInt(1)) }
    println("" + Random::class.simpleName.isNullOrEmpty())
}
