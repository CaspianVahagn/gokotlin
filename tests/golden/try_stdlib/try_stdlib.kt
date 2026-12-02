// the failures of the stdlib are the Kotlin exceptions, so a catch clause sees them (S4-08)
fun firstOfEmpty(): Int {
    try {
        return listOf<Int>().first()
    } catch (e: NoSuchElementException) {
        println("caught " + e.message)
        return -1
    }
}

fun badNumber(s: String): Int {
    try {
        return s.toInt()
    } catch (e: NumberFormatException) {
        println("number " + e.message)
        return 0
    }
}

// NumberFormatException is an IllegalArgumentException
fun asIllegalArgument(s: String) {
    try {
        println(s.toInt())
    } catch (e: IllegalArgumentException) {
        println("as argument: " + e.message)
    }
}

// reduce of an empty list: UnsupportedOperationException
fun reduceEmpty() {
    try {
        println(listOf<Int>().reduce { a, b -> a + b })
    } catch (e: UnsupportedOperationException) {
        println("unsupported " + e.message)
    }
}

fun main() {
    println(firstOfEmpty())
    println(badNumber("12x"))
    println(badNumber("7"))
    reduceEmpty()
    asIllegalArgument("x")
    println("done")
}
