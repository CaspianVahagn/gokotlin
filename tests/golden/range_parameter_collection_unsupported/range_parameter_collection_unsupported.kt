// P-497: the collection functions work on a range written at the call and on a local val of one; a range as a parameter, a property, a var or an element is no Go value
class Box(val r: IntRange) {
    fun list() = r.toList()
}

fun mapped(r: IntRange) = r.map { it * 2 }

fun total(r: IntProgression) = r.sum()

fun inside(r: IntRange) = 3 in r

fun main() {
    var v = 1..3
    println(v.max())
    val ranges = listOf(1..2)
    val either = if (total(1..2) > 3) 1..2 else 2..3
    println(either.toSet())
}
