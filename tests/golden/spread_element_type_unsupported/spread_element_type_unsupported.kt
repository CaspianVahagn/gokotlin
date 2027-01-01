// P-871: a spread of an array whose elements have another Go type and no conversion; it was Go that does not compile
fun count(vararg ps: Pair<String, Any>) = ps.size

fun main() {
    val ps = arrayOf("a" to 1)
    val lists = arrayOf(listOf(1))
    println(count(*ps))
    println(count("z" to "q", *ps))
    println(listOf<List<Any>>(*lists))
    println(setOf<List<Any>>(*lists).size)
}
