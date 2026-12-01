fun twice(x: Int): Int = x * 2

fun main() {
    val a = twice(3).let { outer ->
        twice(outer).let { it + outer }
    }
    println(a)
    val b = twice(2).let { twice(it).let { twice(it) + it } }
    println(b)
    val c = "s".run { also { println(it) } }
    println(c)
}
