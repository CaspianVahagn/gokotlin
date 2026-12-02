// Q72: a private MutableList stored as an element of a List (the chunked / windowed shape) is its slice, not the box.
fun groups(xs: List<Int>, size: Int): List<List<Int>> {
    val result = mutableListOf<List<Int>>()
    var chunk = mutableListOf<Int>()
    for (x in xs) {
        chunk.add(x)
        if (chunk.size == size) {
            result.add(chunk)
            chunk = mutableListOf()
        }
    }
    if (chunk.size > 0) result.add(chunk)
    return result
}

fun pairs(xs: List<String>): List<List<String>> {
    val out = mutableListOf<List<String>>()
    for (i in 0 until xs.size - 1) {
        val pair = mutableListOf<String>()
        pair.add(xs[i])
        pair.add(xs[i + 1])
        out.add(pair)
    }
    return out
}

fun main() {
    println(groups(listOf(1, 2, 3, 4, 5), 2))
    println(pairs(listOf("a", "b", "c")))
    println(listOf(1, 2, 3, 4, 5).chunked(2))
    println(listOf(1, 2, 3, 4).windowed(3))
}
