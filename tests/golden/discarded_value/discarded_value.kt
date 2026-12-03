// an expression statement whose value nothing uses (Q195): dropped when pure, `_ = expr` when evaluating it can have an effect or throw

class Holder(val name: String) {
    init {
        println("Holder " + name)
    }
}

fun first(xs: List<Int>) {
    xs.size
    xs[0]
    xs.isEmpty()
}

fun main() {
    val xs = listOf(1, 2)
    first(xs)
    Holder("a").name.length
    Holder("b").name
    xs.size
    println("done")
    try {
        first(emptyList())
    } catch (e: IndexOutOfBoundsException) {
        println("caught")
    }
}
