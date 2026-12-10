// P-161 (GK-020): toMutableMap / toMap copy a map; String.dropLast / takeLast count bytes (D7); Array and primitive arrays have joinToString.
fun main() {
    val m = mapOf("a" to "1", "b" to "2")
    val copy = m.toMutableMap()
    copy["c"] = "3"
    println(m.size)
    println(copy.size)
    val back = copy.toMap()
    println(back.size)
    println(back["c"])

    val empty = emptyMap<String, Int>()
    val emptyCopy = empty.toMutableMap()
    emptyCopy["x"] = 1
    println(emptyCopy.size)
    println(empty.toMap().size)

    val s = "gokotlin"
    println(s.dropLast(1))
    println(s.dropLast(0))
    println(s.dropLast(20))
    println(s.takeLast(3))
    println(s.takeLast(0))
    println(s.takeLast(20))
    println(s.dropLast(-1))
    println(s.takeLast(-1))
    println("".dropLast(2))
    println("".takeLast(2))

    val names = arrayOf("ada", "grace", "linus")
    println(names.joinToString())
    println(names.joinToString(" | ", "<", ">"))
    println(names.joinToString(transform = { it + "!" }))
    println(Array(0) { "" }.joinToString())

    val nums = intArrayOf(1, 2, 3)
    println(nums.joinToString("+"))
    println(nums.joinToString(prefix = "[", postfix = "]"))
    println(nums.joinToString(transform = { "n$it" }))
    println(booleanArrayOf(true, false).joinToString())
    println(charArrayOf('a', 'b').joinToString(""))
    println(byteArrayOf(1, 2).joinToString("-"))
    println(doubleArrayOf(1.5, 2.0).joinToString())
    println(IntArray(0).joinToString())
}
