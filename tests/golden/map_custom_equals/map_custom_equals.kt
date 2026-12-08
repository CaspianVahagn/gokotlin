// P-25 (Q11, ADR-0043): a class with its own equals / hashCode, a data class with a List field and an open class are keys by hashCode / equals.
class Tag(val name: String) {
    override fun equals(other: Any?): Boolean = other is Tag && other.name.lowercase() == name.lowercase()
    override fun hashCode(): Int = name.lowercase().hashCode()
    override fun toString(): String = "Tag($name)"
}

data class Team(val name: String, val members: List<String>)

data class Measure(val v: Double, val unit: String)

open class Shape(val sides: Int) {
    override fun equals(other: Any?): Boolean = other is Shape && other.sides == sides
    override fun hashCode(): Int = sides
    override fun toString(): String = "Shape($sides)"
}

class Square : Shape(4)

fun main() {
    val counts = mutableMapOf<Tag, Int>()
    counts[Tag("Go")] = 1
    counts[Tag("GO")] = 2
    counts[Tag("kotlin")] = 3
    println(counts.size)
    println(counts[Tag("go")])
    println(counts.containsKey(Tag("KOTLIN")))
    println(counts)
    for ((t, n) in counts) println("${t.name}: $n")

    val tags = hashSetOf(Tag("a"), Tag("A"), Tag("b"))
    println(tags.size)
    println(Tag("B") in tags)

    val teams = mutableSetOf<Team>()
    println(teams.add(Team("x", listOf("a", "b"))))
    println(teams.add(Team("x", listOf("a", "b"))))
    println(teams.add(Team("x", listOf("a"))))
    println(teams.size)
    println(Team("x", listOf("a")) in teams)

    val measures = mapOf(Measure(1.5, "m") to "a", Measure(1.5, "m") to "b", Measure(2.0, "m") to "c")
    println(measures.size)
    println(measures[Measure(1.5, "m")])

    val shapes = mutableSetOf<Shape>(Shape(3), Square())
    println(shapes.size)
    println(Shape(4) in shapes)
    println(shapes.add(Square()))

    val byTag = listOf("a", "B", "b", "c").groupBy { Tag(it) }
    println(byTag.size)
    println(byTag[Tag("b")])
    val unique = listOf(Tag("x"), Tag("X"), Tag("y")).toSet()
    println(unique.size)
    println(tags == hashSetOf(Tag("B"), Tag("A")))
}
