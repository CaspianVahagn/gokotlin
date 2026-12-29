// P-812: an `IndexedValue` of a list goes nowhere as one of a list of a wider type; the way out is in indexed_value. As a key it is reported by with_index_set_unsupported.
interface Shape

class Square : Shape

fun count(w: IndexedValue<List<Shape>>): Int = w.value.size

fun main() {
    val squares = IndexedValue(1, listOf(Square()))
    println(count(squares))
}
