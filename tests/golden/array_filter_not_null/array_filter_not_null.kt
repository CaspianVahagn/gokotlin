// P-120 (Q477): filterNotNull on an array of nullable elements (Q475 workaround in the Bubble Tea showcase: `toList().filterNotNull()`).
fun main() {
    val names: Array<String?> = arrayOf("a", null, "c")
    println(names.filterNotNull())
    val numbers: Array<Int?> = arrayOf(null, 2, null, 4)
    println(numbers.filterNotNull().sum())
}
