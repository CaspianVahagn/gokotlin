// for-loops over collections (S2-03). Map order is Go's (D14, unspecified): every loop over a map here is order independent.

val primes = listOf(2, 3, 5, 7)

fun sumValues(m: Map<String, Int>): Int {
    var sum = 0
    for ((_, v) in m) {
        sum += v
    }
    return sum
}

fun main() {
    // element, index + element, indices
    for (p in primes) {
        println(p)
    }
    for ((i, p) in primes.withIndex()) {
        println("$i -> $p")
    }
    for (i in primes.indices) {
        println(primes[i] * i)
    }
    for (i in primes.indices.reversed()) {
        println(i)
    }

    // maps
    val scores = mapOf("ann" to 3, "bob" to 4)
    println(sumValues(scores))
    var keyChars = 0
    for ((k, v) in scores) {
        keyChars += v * 100
        if (k == "ann") {
            println("ann has $v")
        }
    }
    println(keyChars)
    var keys = 0
    for (k in scores.keys) {
        if (k == "bob") {
            keys += 1
        }
    }
    println(keys)
    var values = 0
    for (v in scores.values) {
        values += v
    }
    println(values)
    for ((k, _) in mapOf("only" to 1)) {
        println(k)
    }

    // sets
    var setSum = 0
    for (x in setOf(1, 2, 3)) {
        setSum += x
    }
    println(setSum)

    // a loop whose variable is unused, and a list that a loop body does not touch
    var count = 0
    for (p in primes) {
        count += 1
    }
    println(count)

    // arrays and strings
    val letters = arrayOf("a", "b")
    for ((i, l) in letters.withIndex()) {
        println("$i$l")
    }
    for (c in "ab") {
        println(c)
    }
}
