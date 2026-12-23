// P-443: a Go slice of structs by value cannot be a `MutableList` of Kotlin's elements anywhere but at its own place.
import go.encoding.xml.Attr
import go.encoding.xml.StartElement

fun grow(xs: MutableList<Attr>) { xs.add(Attr()) }

fun give(start: StartElement): MutableList<Attr> = start.attr

class Holder(val attrs: MutableList<Attr>)

fun main() {
    val start = StartElement()
    grow(start.attr)
    var attrs = start.attr
    println(attrs.size)
    println(Holder(start.attr).attrs.size)
    start.attr.sortBy { it.value }
    println(give(start).size)
}
