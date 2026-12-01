// the select block holds the cases and nothing else; a case is a lambda literal; a case block cannot return (S5-06)
fun foreign(ch: RecvChan<Int>) {
    select {
        println("before")
        onReceive(ch) { v -> println(v) }
    }
}

fun notLiteral(ch: RecvChan<Int>) {
    val handler = { v: Int -> println(v) }
    select {
        onReceive(ch, handler)
    }
}

fun twoDefaults() {
    select {
        default { }
        default { }
    }
}

fun leaves(ch: RecvChan<Int>): Int {
    select {
        onReceive(ch) { v ->
            if (v > 0) return@onReceive
            println(v)
        }
    }
    return 0
}

fun asValue(ch: SendChan<Int>) {
    println(ch.send(1))
}

fun main() {
    val ch = Chan<Int>(1)
    foreign(ch)
    notLiteral(ch)
    twoDefaults()
    println(leaves(ch))
    asValue(ch)
}
