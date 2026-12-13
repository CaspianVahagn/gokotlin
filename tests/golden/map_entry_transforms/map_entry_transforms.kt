// P-305 (GK-113): Map.map, mapNotNull, flatMap, filterNot, filterValues, any, all, none, count with entry lambdas.
fun main() {
    val args = mapOf("a" to "1", "b" to "22", "c" to "")
    println(args.map { (k, v) -> k + "=" + v }.sorted())
    println(args.mapNotNull { (k, v) -> if (v.isEmpty()) null else k + v.length }.sorted())
    println(args.flatMap { (k, v) -> listOf(k, v) }.sorted())
    println(args.filterNot { (_, v) -> v.isEmpty() }.keys.sorted())
    println(args.filterValues { it.length > 1 }.keys.sorted())
    println(args.any { (_, v) -> v.length == 2 })
    println(args.all { (k, _) -> k.length == 1 })
    println(args.none { e -> e.key == "z" })
    println(args.count { (_, v) -> v.isNotEmpty() })
}
