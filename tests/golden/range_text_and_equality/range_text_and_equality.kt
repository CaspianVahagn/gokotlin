// P-497: the text, the equality and `contains` of a range written at the call or kept in a local `val`; `i in xs.indices`
fun has(xs: List<Int>, i: Int) = i in xs.indices

fun valid(s: String, i: Int) = i in s.indices && s[i] != ' '

fun outside(xs: IntArray, i: Int): Boolean {
    if (i !in xs.indices) return true
    return xs[i] < 0
}

fun load(): List<Int> {
    print("load ")
    return listOf(1)
}

fun index(): Int {
    print("index ")
    return 0
}

fun main() {
    println(1..5)
    println(1 until 5)
    println(10 downTo 1 step 4)
    println(1..9 step 3)
    println('a'..'c')
    println((1L..4L).toString())
    val r = 2..load().size + 3
    println(r)
    println("$r and ${r step 2}")
    println("r = " + r + "; " + (1..2))
    println(r == 2..4)
    println(r != 2..4)
    println(r == (2..4 step 1))
    println((2..4 step 1) == r)
    println((5..1) == (3..2))
    println((1..5).equals(1..5))
    println((1..9 step 3) == (1..7 step 3))
    println((1..5).contains(3))
    println(r.contains(5))
    println(5 !in r)
    val some: Int? = 3
    val none: Int? = null
    println("${some in 1..5} ${none in 1..5}")
    println("${has(listOf(1), 0)} ${has(listOf(1), 1)} ${valid("a ", 1)} ${outside(intArrayOf(1), 1)}")
    println(index() in load().indices)
    println(load().indices.contains(index()))
    println(load().indices)
}
