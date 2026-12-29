// P-822: `indices` of a String in a `var`, a property or the result of a call, at a call that walks, reads or takes the range. The receiver is read once, before the other arguments.

class Doc(var text: String, val title: String) {
    fun weight(): Int = text.indices.fold(0) { a, i -> a + i + 1 }
}

var calls = 0

fun next(): String {
    calls++
    return "xyz"
}

fun rewrite(d: Doc): String {
    d.text = "changed"
    return "abc"
}

inline fun total(r: Iterable<Int>): Int {
    var n = 0
    for (i in r) n += i
    return n
}

fun walked() {
    var u = "ab"
    u += "c"
    println(u.indices.fold(0) { a, x -> a + x + 1 })
    println(u.indices.map { u[it] })
    println(next().indices.map { it * 2 })
    println(calls)
    val d = Doc("body", "title")
    println("${d.weight()} ${d.text.indices.filter { it > 1 }} ${d.title.indices.sum()} ${total(d.text.indices)}")
    println(u.indices.zip(u.toList()))
    for (i in u.indices) print(u[i])
    println()
}

fun readOnce() {
    var u = "abc"
    println(u.indices.fold(run { u = "longer"; 0 }) { a, x -> a + x })
    val d = Doc("abc", "")
    println(d.text.indices.fold(run { d.text = "longer"; 0 }) { a, x -> a + x })
    println(next().indices.fold(run { println("argument $calls"); 0 }) { a, x -> a + x })
    println(d.text.substring(rewrite(d).indices))
    val r = u.indices
    u = "z"
    println("${r.last} ${r.toList()} ${u.indices}")
}

/** Functions that take the two bounds of the range. */
fun bounds() {
    var u = "wor"
    u += "ld"
    val d = Doc("ab", "abc")
    println(u.substring(d.text.indices) + " " + u.slice(d.title.indices) + " " + u.removeRange(d.text.indices) + " " + u.replaceRange(next().indices, "-"))
    println(u.substring("".indices) + "|")
    println(listOf(1, 2, 3, 4, 5, 6).slice(u.indices))
    println(intArrayOf(1, 2, 3).sliceArray(d.text.indices).toList())
    println(u.indices.asSequence().map { it * it }.toList())
    println("${u.indices.last} ${u.indices.count()} ${7 in u.indices} ${7.coerceIn(u.indices)} ${u.indices.random() < 5}")
    // the same for a list and an array
    println("hello".substring(listOf(1, 2).indices) + " " + intArrayOf(1, 2, 3).slice(intArrayOf(9).indices) + " " + listOf(4, 5).indices.asSequence().toList())
}

fun main() {
    walked()
    readOnce()
    bounds()
}
