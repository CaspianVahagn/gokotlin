fun asInt(x: Any): Int = x as Int

fun main() {
    val list = listOf(1, 2, 3)
    try {
        println(list[10])
    } catch (e: IndexOutOfBoundsException) {
        println("ioobe")
    }

    val zero = 0
    try {
        println(1 / zero)
    } catch (e: ArithmeticException) {
        println(e.message)
    }

    try {
        println(asInt("text"))
    } catch (e: ClassCastException) {
        println("cce")
    }

    // a runtime panic is a RuntimeException, whatever its kind (S4-03)
    val minus = -1
    try {
        println(list[minus])
    } catch (e: RuntimeException) {
        println("runtime")
    }

    println(list[1])
    println(1 / 3)
}
