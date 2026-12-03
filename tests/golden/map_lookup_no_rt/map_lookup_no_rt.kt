// P-18 (Q67, Q73): a presence test that is the condition of an `if` or the value of a `val` is `_, ok := m[k]`, and `getOrDefault` with a constant or a local
// as default is `v, ok := m[k]`; a result list of a known size is made by `make`. None of them calls rt.HasKey / rt.GetOrDefault.
fun main() {
    val stock = mutableMapOf("apple" to 3, "pear" to 0)
    val names = setOf("apple", "fig")
    if (stock.containsKey("apple")) println("has apple")
    if (!stock.containsKey("kiwi")) println("no kiwi")
    val key = "fig"
    if (key in names) println("fig is a name") else println("fig is not a name")
    // a local named `ok` is not hidden by the flag of the test
    val ok = stock.containsKey("apple")
    if (!names.contains("plum")) println("plum is not a name, ok = $ok")
    val hasPear = stock.containsKey("pear")
    println(hasPear)
    val kiwis = stock.getOrDefault("kiwi", -1)
    val apples = stock.getOrDefault("apple", -1)
    println(kiwis + apples)
    val fallback = 7
    val pears = stock.getOrDefault("kiwi", fallback)
    println(pears)
    println(names.map { it.length }.sorted())
    println(listOf(1, 2, 3).map { "n$it" })
    println(listOf(2, 1, 2).distinct())
}
