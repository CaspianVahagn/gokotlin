// P-114 (Q453, Q468): collection and builder calls the launcher spike missed
class Person(val name: String, val age: Int)

fun main() {
    // Array.contains and `in`
    val names = arrayOf("ada", "bob")
    println(names.contains("bob"))
    println("eve" in names)
    println("eve" !in names)
    println(arrayOf<String>().contains("x"))
    val numbers = arrayOf(3, 1, 2)
    println(2 in numbers)
    println(5 in numbers)

    // StringBuilder(String)
    val sb = StringBuilder("ab")
    sb.append("c")
    sb.append('d')
    println(sb.toString())
    val empty = StringBuilder("")
    empty.append(7)
    println(empty.toString())

    // maxOfOrNull
    println(listOf(1, 3, 2).maxOfOrNull { it * 2 })
    println(listOf("a", "ccc", "bb").maxOfOrNull { it.length })
    println(emptyList<Int>().maxOfOrNull { it })
    println(listOf(1L, 5L).maxOfOrNull { it * 10L })
    println(listOf(1.5, 0.5).maxOfOrNull { it * 2.0 })
    println(emptyList<String>().maxOfOrNull { it.length } ?: -1)

    // sortedWith: compareBy and a Comparator; equal elements keep their order
    println(listOf("bb", "a", "ccc", "dd").sortedWith(compareBy { it.length }))
    println(listOf("bb", "a", "ccc", "dd").sortedWith(compareByDescending { it.length }))
    val byLast = Comparator<String> { a, b -> a.last().compareTo(b.last()) }
    println(listOf("xb", "ya", "zc", "wa").sortedWith(byLast))
    println(emptyList<Int>().sortedWith(compareBy { it }))
    val people = listOf(Person("ann", 30), Person("bob", 25), Person("cy", 30))
    println(people.sortedWith(compareByDescending { it.age }).map { it.name })
    val original = listOf(3, 1, 2)
    println(original.sortedWith(compareBy { it }))
    println(original)
}
