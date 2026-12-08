// P-18 (Q11, ADR-0024), P-25 (ADR-0043): a class whose equals Kotlin would call (own equals, a List / Double / nullable field, an open class, a List) is a key by
// hashCode / equals now (golden `map_custom_equals`, `set_of_lists`); what stays unsupported is a nullable key, also as the type of a field of a class.
class Tag(val name: String) {
    override fun equals(other: Any?): Boolean = other is Tag && other.name.lowercase() == name.lowercase()
    override fun hashCode(): Int = name.lowercase().hashCode()
}

data class Maybe(val label: String?, val n: Int)

open class Shape

fun main() {
    val tags = mutableSetOf<Tag>()
    val maybe = mapOf<Maybe, Int>()
    val shapes = setOf<Shape>()
    val lists = mutableSetOf<List<Int>>()
    val nullable = setOf<Int?>()
    val nullableMap = mutableMapOf<String?, Int>()
    println(tags.size + maybe.size + shapes.size + lists.size + nullable.size + nullableMap.size)
}
