// P-460: `distinct`, `toSet` and `groupBy { it }` compare Go structs by identity in a Go map, which does not exist.
import go.encoding.xml.StartElement

fun main() {
    val s = StartElement()
    println(s.attr.distinct().size)
    println(s.attr.toSet().size)
    println(s.attr.groupBy { it }.size)
    println(s.attr.associateBy { it }.size)
}
