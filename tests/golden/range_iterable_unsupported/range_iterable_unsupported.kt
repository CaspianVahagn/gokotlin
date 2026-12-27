// P-780: a range kept as a nullable type or with a wider element type is reported at the read
fun main() {
    val n: Iterable<Int>? = 1..3
    println(n?.count())
    val m: Iterable<Int>? = 1..3
    if (m != null) println(m.count())
    val a: Iterable<Any> = 1..3
    println("$a")
    println((1..3)?.count())
}
