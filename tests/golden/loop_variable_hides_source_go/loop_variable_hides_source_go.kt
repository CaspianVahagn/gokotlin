// P-813: the forms without a JVM counterpart whose source has the name of the variable: channels, `select`, Go slices and Go errors
import go.strconv.atoi
import go.strings.fields

fun drain(ch: RecvChan<Int>) {
    for (ch in ch) println("ch $ch")
}

fun take(ch: Chan<Int>, n: Int) {
    for (n in 1..n) ch.send(n)
    select { onReceive(ch) { ch -> println("got $ch") } }
    ch.close()
    for (n in ch) println("rest $n")
}

fun words(s: String) {
    for (s in fields(s)) println("word $s")
    fields(s).withIndex().forEach { (s, w) -> println("$s $w") }
}

fun number(s: String): Int {
    if (s != "") {
        val s = try { atoi(s) } catch (e: Exception) { s.length * 100 }
        return s
    }
    return 0
}

fun spawn(n: Int) {
    val done = Chan<Int>(n)
    for (n in 1..n) go { done.send(n) }
    var sum = 0
    repeat(n) { n -> sum += done.receive() ?: n }
    println("sum $sum")
}

fun main() {
    val ch = Chan<Int>(3)
    ch.send(1)
    ch.send(2)
    ch.close()
    drain(ch)
    take(Chan(3), 3)
    words("a b")
    println("${number("12")} ${number("abc")} ${number("")}")
    spawn(3)
}
