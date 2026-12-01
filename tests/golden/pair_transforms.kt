fun main() {
    val names = listOf("ann", "bob", "cy")
    val ages = listOf(30, 25, 41)
    val zipped = names.zip(ages)
    println(zipped.size)
    for ((name, age) in zipped) {
        println("$name is $age")
    }
    println(names.zip(listOf(1, 2)).size)
    val labels = names.zip(ages) { n, a -> n + a }
    println(labels[2])

    val byName = names.associate { it to it.length }
    println(byName["bob"])
    println(byName.size)

    val (even, odd) = listOf(1, 2, 3, 4, 5).partition { it % 2 == 0 }
    println(even.size)
    println(odd.size)
    println(odd[1])

    val (ns, as2) = zipped.unzip()
    println(ns[0])
    println(as2[2])

    val scores = mapOf("a" to 1, "b" to 5, "c" to 7)
    val high = scores.filter { it.value > 3 }
    println(high.size)
    println(high["c"])
    val doubled = scores.mapValues { (_, v) -> v * 2 }
    println(doubled["b"])
    val upper = scores.mapKeys { it.key.uppercase() }
    println(upper["A"])
    val small = scores.filter { (k, v) -> k == "a" && v == 1 }
    for ((k, v) in small) {
        println("$k=$v")
    }
    val one = mapOf("only" to 9).toList()
    println(one[0])
    println(one.size)
}
