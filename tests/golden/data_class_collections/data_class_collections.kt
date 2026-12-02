// Q169: toString / equals / hashCode of a data class are structural over List, Set and Map fields, as in Kotlin.
data class Team(val name: String, val members: List<String>)

data class Index(val ids: Set<Int>, val scores: Map<String, Int>)

data class Matrix(val rows: List<List<Int>>)

fun main() {
    val a = Team("core", listOf("ann", "bob"))
    val b = Team("core", listOf("ann", "bob"))
    val c = Team("core", listOf("ann"))
    println(a)
    println(a == b)
    println(a == c)
    println(a.hashCode() == b.hashCode())
    println(a.hashCode())
    println(a.copy(name = "ops"))

    val i = Index(setOf(1, 2, 3), mapOf("x" to 1, "y" to 2))
    println(i)
    println(i == Index(setOf(1, 2, 3), mapOf("y" to 2, "x" to 1)))
    println(i.hashCode() == Index(setOf(2, 3, 1), mapOf("x" to 1, "y" to 2)).hashCode())

    val m = Matrix(listOf(listOf(1, 2), listOf(3)))
    println(m)
    println(m == Matrix(listOf(listOf(1, 2), listOf(3))))
    println(listOf(1, 2) == listOf(1, 2))
    println(listOf(1, 2) != listOf(2, 1))
    println(listOf(1, 2, 3).hashCode())
    println(listOf("a", "b").toString())
    println(setOf(1) == setOf(1))
    println(mapOf(1 to "a") == mapOf(1 to "a"))
    val mutable = mutableListOf(1, 2)
    println(mutable == listOf(1, 2))
    println("list: $mutable")
}
