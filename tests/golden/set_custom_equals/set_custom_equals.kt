// P-18 (Q11, ADR-0024): a Go map compares keys with ==, so a class whose equals Kotlin would call cannot be a key; each use names why and the alternatives.
class Tag(val name: String) {
    override fun equals(other: Any?): Boolean = other is Tag && other.name.lowercase() == name.lowercase()
    override fun hashCode(): Int = name.lowercase().hashCode()
}

data class Custom(val id: Int) {
    override fun equals(other: Any?): Boolean = other is Custom
    override fun hashCode(): Int = 1
}

data class Team(val name: String, val members: List<String>)

data class Maybe(val label: String?, val n: Int)

data class Measure(val v: Double)

open class Shape

fun main() {
    val tags = mutableSetOf<Tag>()
    val custom = mutableMapOf<Custom, Int>()
    val teams = setOf<Team>()
    val maybe = mapOf<Maybe, Int>()
    val measures = setOf<Measure>()
    val shapes = setOf<Shape>()
    val lists = mutableSetOf<List<Int>>()
    val nullable = setOf<Int?>()
}
