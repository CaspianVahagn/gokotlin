// P-862: a `select` without a case would wait forever
fun value(): Int = select { }

fun statement() {
    select<Unit> { }
    select<Unit> { return@select }
}

fun main() {
    val x = select<Int> { }
    println(x)
    statement()
    println(value())
}
