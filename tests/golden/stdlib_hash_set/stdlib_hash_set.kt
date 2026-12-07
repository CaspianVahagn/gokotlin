// P-116 (Q467): HashSet and hashSetOf; the order of a set is a Go map's, so the output is sorted
fun main() {
    val seen = HashSet<String>()
    println(seen.add("a"))
    println(seen.add("b"))
    println(seen.add("a"))
    println(seen.size)
    println(seen.contains("b"))
    println("c" in seen)
    println(seen.sorted())
    seen.remove("a")
    println(seen.sorted())

    val numbers = hashSetOf(3, 1, 3, 2)
    println(numbers.size)
    println(numbers.sorted())

    val copy = HashSet(listOf("x", "y", "x"))
    println(copy.sorted())
    val empty = hashSetOf<Int>()
    println(empty.isEmpty())
    val s: MutableSet<Int> = HashSet()
    s.add(7)
    println(s.sorted())
}
