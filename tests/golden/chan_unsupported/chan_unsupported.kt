// the select block holds the cases and nothing else; a case is a lambda literal; a select is a statement (S5-06)
fun foreign(ch: RecvChan<Int>) {
    select {
        println("before")
        onReceive(ch) { v -> println(v) }
    }
}

// P-232: the arguments of the cases may need statements (they run before the Go select), a statement of the block is still rejected
fun statementBesideArgs(a: RecvChan<Int>, b: RecvChan<Int>, first: Boolean) {
    select {
        if (first) println("first")
        onReceive(if (first) a else b) { v -> println(v) }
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

fun asValue(ch: SendChan<Int>) {
    println(ch.send(1))
}

fun main() {
    val ch = Chan<Int>(1)
    foreign(ch)
    statementBesideArgs(ch, ch, true)
    notLiteral(ch)
    twoDefaults()
    asValue(ch)
}
