// P-814: a view or a range reads its `var` where the loop starts, without a temporary, when nothing between the two can change it
fun initial() = 0

fun quiet(k: Int) {
    var n = 3
    n += k
    println((1..n).fold(0) { a, x -> a + x })
    println((1..n).fold(initial()) { a, x -> a + x })
    println((1..n).map { it * 2 })
    println((0 until n).joinToString("-"))
    (1..n).forEach { print("$it ") }
    println()
    var s = setOf(1)
    if (k > 5) s = setOf(2)
    println(s.withIndex().fold(initial()) { a, (_, x) -> a + x })
    s.withIndex().forEach { (i, x) -> println("$i $x") }
    var m = mapOf(1 to 2)
    if (k > 5) m = mapOf()
    println(m.values.fold(initial()) { a, x -> a + x })
    println(m.entries.map { (a, b) -> a + b })
    var arr = intArrayOf(1, 2)
    if (k > 5) arr = intArrayOf()
    println(arr.withIndex().fold(initial()) { a, (i, x) -> a + i * x })
    n = 0
    s = setOf()
    m = mapOf()
    arr = intArrayOf()
    println("$n $s $m ${arr.size}")
}

// Go evaluates what `range` walks once: an assignment in the body needs no temporary for a view, only for the bound of a counting loop
fun changedInBody() {
    var s = setOf(1)
    s.withIndex().forEach { (i, x) -> s = setOf(7, 8); println("$i $x") }
    var m = mapOf(1 to 2)
    println(m.values.map { m = mapOf(3 to 4); it })
    var arr = intArrayOf(1, 2)
    arr.withIndex().forEach { (i, x) -> arr = intArrayOf(7, 8); println("$i $x") }
    var n = 3
    println((1..n).map { n = 1; it })
    println("${s.size} $m ${arr.size} $n")
}

// a lambda assigns the variables, but nothing calls it before the loops
fun captured() {
    var n = 3
    var m = mapOf(1 to 2)
    val change = { n = 9; m = mapOf(5 to 9) }
    println((1..n).fold(0) { a, x -> a + x })
    println(m.values.fold(0) { a, x -> a + x })
    change()
    println(m.keys.fold(n) { a, x -> a + x })
}

fun main() {
    quiet(1)
    changedInBody()
    captured()
}
