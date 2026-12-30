// P-855: as property_initializer_tuple, of a value class with several properties
value class Point(val x: Int, val y: String)

fun one() = 1

val i = one()
val some: Point? = if (i == 1) Point(1, "a") else null
val none: Point? = if (i == 2) Point(1, "a") else null
val notNull = if (i == 1) Point(3, "c") else Point(2, "b")
val byWhen: Point? = when (i) {
    1 -> some
    else -> null
}
val elvis = none ?: notNull

object Single {
    val some: Point? = if (i == 1) Point(9, "o") else null
}

fun main() {
    println("$some $none $notNull $byWhen $elvis ${Single.some}")
    println("${none == null} ${some == byWhen} ${some?.x} ${byWhen!!.y}")
}
