// P-443: an element of a Go slice of structs that is read into a variable is a copy; a write to it that goes nowhere else is warned about.
import go.encoding.xml.Attr
import go.encoding.xml.StartElement

fun main() {
    val start = StartElement()
    start.attr.add(Attr())
    for (a in start.attr) a.value = "lost"
    start.attr.forEach { it.value = "lost" }
    start.attr.first { it.value == "" }.value = "lost"
    val a = start.attr[0]
    a.value = "lost"
    println(start.attr[0].value == "")

    // no warning: at the element, put back, passed on, a copy that was asked for
    start.attr[0].value = "a"
    start.attr[0].apply { value += "b" }
    for (i in start.attr.indices) {
        val x = start.attr[i]
        x.value += "c"
        start.attr[i] = x
    }
    val more = start.attr[0]
    more.value = "d"
    start.attr.add(more)
    val copy = start.attr[0].copy()
    copy.value = "e"
    println(start.attr.map { it.value })
}
