fun show(label: String, xs: List<Int>) {
    var line = label + ":"
    for (x in xs) {
        line += " " + x
    }
    println(line)
}

fun kind(x: Int, xs: List<Int>, s: Set<Int>): String {
    return when (x) {
        in xs -> "list"
        !in s -> "not in set"
        0 -> "zero"
        else -> "other"
    }
}

fun main() {
    // creation and read access
    val fixed = listOf(10, 20, 30)
    val none = emptyList<Int>()
    println(fixed.size)
    println(none.isEmpty())
    println(fixed.isEmpty())
    println(fixed[1])
    println(fixed[fixed.lastIndex])

    // mutation
    val xs = mutableListOf(1, 2)
    xs.add(3)
    xs.addAll(fixed)
    show("added", xs)
    xs[0] = 5
    xs.removeAt(1)
    show("edited", xs)
    xs.remove(30)
    show("removed", xs)
    println(xs.remove(99))

    // membership
    println(20 in xs)
    println(21 !in xs)
    println(xs.contains(5))
    println(xs.indexOf(3))
    if (3 in xs) {
        println("has 3")
    }

    // iteration
    for (i in xs.indices) {
        println("$i=${xs[i]}")
    }
    for ((i, x) in fixed.withIndex()) {
        println("$i:$x")
    }
    var sum = 0
    for (x in xs) {
        sum += x
    }
    println(sum)

    // strings and chars: a for loop walks the code points
    var letters = ""
    for (c in "héllo") {
        letters += c
        letters += "."
    }
    println(letters)

    // builders
    val built = buildList {
        add(1)
        add(2)
        addAll(fixed)
    }
    show("built", built)
    xs.clear()
    println(xs.size)

    // arrays
    val a = IntArray(3)
    a[1] = 7
    var total = 0
    for (v in a) {
        total += v
    }
    println(total)
    val words = arrayOf("x", "y")
    for (w in words) {
        println(w)
    }
    for (i in words.indices) {
        println(i)
    }

    // `in` as a when branch
    println(kind(1, listOf(1), setOf(2)))
    println(kind(5, listOf(1), setOf(2)))
    println(kind(0, listOf(1), setOf(0)))
    println(kind(2, listOf(1), setOf(2)))
}
