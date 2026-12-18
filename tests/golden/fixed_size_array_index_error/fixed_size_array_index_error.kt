// P-380 (ADR-0056): a constant index outside a fixed-size array is an error (Go rejects it at compile time, Kotlin would throw at run time)
const val LAST = 255

private val table = BooleanArray(256)
private val filled = IntArray(4).also { it[4] = 1 }

class Holder {
    private val slots = arrayOfNulls<String>(8)
    fun first(): String? = slots[8 - 1]
    fun past(): String? = slots[slots.size]
}

fun main() {
    println(table[LAST])
    println(table[LAST + 1])
    table[-1] = true
    println(table['a'.code * 3])
    println(filled[0])
}
