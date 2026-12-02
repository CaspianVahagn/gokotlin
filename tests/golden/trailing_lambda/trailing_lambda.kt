fun repeatN(n: Int, body: (Int) -> Unit) {
    for (i in 1..n) body(i)
}

fun fold(start: Int, n: Int, step: (Int, Int) -> Int): Int {
    var acc = start
    for (i in 1..n) acc = step(acc, i)
    return acc
}

fun withLabel(label: String, body: () -> Unit) {
    println(label)
    body()
}

fun main() {
    repeatN(3) { println(it) }
    println(fold(0, 4) { acc, i -> acc + i })
    withLabel("start") {
        println("inside")
    }
    repeatN(2) { i -> println(i * 10) }
}
