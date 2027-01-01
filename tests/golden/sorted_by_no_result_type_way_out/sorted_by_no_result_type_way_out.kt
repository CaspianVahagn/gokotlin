// P-871: the way out of sorted_by_no_result_type_unsupported
fun main() {
    try {
        println(listOf(3, 1).sortedBy<Int, Int> { TODO() })
    } catch (e: NotImplementedError) {
        println("todo")
    }
}
