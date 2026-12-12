fun batches(): Int {
    val out = ArrayList<MutableList<String>>()
    out.add(ArrayList())
    out.add(mutableListOf("a", "b"))
    var n = 0
    for (b in out) n += b.size
    return n
}

fun main() {
    println(batches())
    val out = ArrayList<MutableList<String>>()
    out.add(mutableListOf("a", "b"))
    out.add(mutableListOf("c"))
    for (b in out) {
        println(b.size)
        println("a" in b)
        println(listOf("x") + b)
        println(b[0])
        b.add("z")
        println(b)
    }
    val ro: List<MutableList<Int>> = listOf(mutableListOf(1, 2), mutableListOf(3))
    for (b in ro) {
        println(b.size + b[b.size - 1])
        println(2 in b)
        println(b + listOf(9))
    }
    ro.forEach { b -> println(b.size) }
    for ((i, b) in ro.withIndex()) println("$i ${b.size}")
    println(out[1].size)
    println("z" in out[0])
    println(out)
    // the loop variable is the element itself: an `add` through it changes the list in `out`
    for (b in out) {
        b.add("w")
        for (x in b) print(x)
        println()
    }
    println(out)
    val m = HashMap<String, MutableList<String>>()
    m["k"] = mutableListOf("v")
    for ((k, v) in m) {
        v.add(k)
        println("$k ${v.size} ${"k" in v}")
    }
    for (v in m.values) println(v.size + v.lastIndex)
    println(m)
    val pairs = listOf(Pair(mutableListOf(1, 2), "p"), Pair(mutableListOf(3), "q"))
    for ((a, s) in pairs) println("$s ${a.size} ${a + listOf(0)}")
    ro.forEach { b -> b.add(b.size) }
    println(ro)
    var total = 0
    out.forEach { total += it.size }
    println(total)
}
