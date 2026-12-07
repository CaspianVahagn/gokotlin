// P-116 (Q467): `computed == nullable`, the non-null operand first
fun home(): String = "jdk25"

var calls = 0

fun next(): Int {
    calls++
    return calls
}

fun main() {
    val found: String? = "jdk25"
    val missing: String? = null
    println(home() == found)
    println(home() != found)
    println(home() == missing)
    println(home() != missing)
    println((home() + "") == found)

    val n: Int? = 2
    println(next() == n)
    println(next() == n)
    println(next() != n)

    // the right operand is read after the left one has run
    var limit: Int? = 5
    fun bump(): Int {
        limit = 7
        return 7
    }
    println(bump() == limit)
    var other: Int? = 1
    fun reset(): Int {
        other = 3
        return 3
    }
    println(reset() != other)
}
