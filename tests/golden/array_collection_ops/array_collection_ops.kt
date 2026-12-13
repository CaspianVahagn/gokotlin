// P-263 (GK-103): the List operations on Array<out T> and on a vararg parameter, empty and non-empty.
fun mapped(vararg xs: String): List<String> = xs.map { it + "!" }
fun chain(vararg xs: String): List<Int> = xs.filter { it.length > 1 }.map { it.length }
fun total(vararg xs: String): Int = xs.sumOf { it.length }

fun run(label: String, vararg xs: String) {
    println("-- $label")
    println(xs.map { it.uppercase() })
    println(xs.mapIndexed { i, s -> "$i$s" })
    println(xs.mapNotNull { if (it.length > 1) it.length else null })
    println(xs.filter { it.length > 1 })
    println(xs.filterNot { it.length > 1 })
    var seen = ""
    xs.forEach { seen += it }
    xs.forEachIndexed { i, s -> seen += "$i$s" }
    println(seen)
    println(xs.any())
    println(xs.any { it == "bb" })
    println(xs.none())
    println(xs.none { it == "bb" })
    println(xs.all { it.isNotEmpty() })
    println(xs.count())
    println(xs.count { it.length == 1 })
    println(xs.find { it.length > 1 })
    println(xs.firstOrNull { it.length == 1 })
    println(xs.lastOrNull { it.length == 1 })
    println(xs.indexOf("bb"))
    println("bb" in xs)
    println(xs.sumOf { it.length })
    println(xs.sumOf { it.length.toLong() })
    println(xs.sumOf { it.length / 2.0 })
    println(xs.associate { it to it.length })
    println(xs.associateBy { it.length })
    println(xs.associateWith { it.length })
    println(xs.groupBy { it.length })
    println(xs.flatMap { listOf(it, it) })
    println(xs.sortedBy { -it.length })
    println(xs.toSet())
    val m = xs.toMutableList()
    m.add("z")
    println(m)
    println(xs.reversed())
}

fun main() {
    run("vararg empty")
    run("vararg", "a", "bb", "a", "ccc")
    val arr = arrayOf("x", "bb")
    println(arr.map { it + "?" })
    println(arr.filter { it.length > 1 })
    println(arr.any { it == "x" })
    val none = arrayOf<String>()
    println(none.map { it + "?" })
    println(none.firstOrNull { it.isEmpty() })
    println(mapped("p", "q"))
    println(chain("a", "bb", "ccc"))
    println(total("a", "bb"))
    val nums = arrayOf(3, 1, 2)
    println(nums.sortedBy { it })
    println(nums.reversed())
}
