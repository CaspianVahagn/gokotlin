data class Point(val x: Int, val y: Int)

fun pair(): Pair<Int, String> = Pair(7, "seven")

fun main() {
    val (a, b) = 1 to "x"
    println(a)
    println(b)
    val (n, s) = pair()
    println("$n $s")
    val p = Pair(3, 4)
    val (c, d) = p
    println(c * d)
    val (_, second) = Pair("skip", "keep")
    println(second)
    val (first, _) = Pair("keep", "skip")
    println(first)
    val (x, y, z) = Triple(1, 2, 3)
    println(x + y + z)
    val (px, py) = Point(5, 6)
    println(px * py)

    val m = mapOf("one" to 1)
    for ((k, v) in m) {
        println("$k=$v")
    }
    for ((k, _) in m) {
        println(k)
    }
    for ((_, v) in m) {
        println(v)
    }
    val pairs = listOf(1 to "a", 2 to "b", 3 to "c")
    for ((num, name) in pairs) {
        println("$num$name")
    }
    for ((i, e) in listOf("p", "q").withIndex()) {
        println("$i:$e")
    }
    pairs.forEach { (num, name) -> println(name + num) }
    pairs.forEach { (_, name) -> println(name) }
    val sums = pairs.map { (num, name) -> name + (num * 2) }
    println(sums.size)
    println(sums[2])
    var (lo, hi) = Pair(1, 9)
    lo += 1
    hi -= 1
    println("$lo $hi")
    println(letDestructure(Pair(4, 2)))
    println(swapped())
}

fun letDestructure(p: Pair<Int, Int>): Int = p.let { (a, b) -> a * 10 + b }

fun swapped(): Int {
    val (a, b) = letDestructure(Pair(1, 2)) to 0
    return a + b
}
