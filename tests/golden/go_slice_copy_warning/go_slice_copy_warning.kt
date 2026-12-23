// P-443: an element of a Go slice of structs that is read into a variable is a copy; a write to it that goes nowhere else is warned about.
import go.encoding.xml.Attr
import go.encoding.xml.StartElement

class Doc(var root: StartElement?)

fun mark(a: Attr) {
    a.value = "lost"
}

fun Attr.valued(v: String): Attr {
    value = v
    return this
}

fun StartElement.named(name: String): Attr? = attr.firstOrNull { it.name.local == name }

/** The write goes to a copy that a safe call, a branch, a list, a pair or a function handed on. */
fun lost(doc: Doc?, start: StartElement, first: Boolean) {
    val a = doc?.root?.attr?.get(0)
    a?.value = "lost"
    val b = if (first) start.attr[0] else start.attr.last()
    b.value = "lost"
    val c = start.attr.getOrNull(0) ?: return
    c.name.local = "lost"
    start.attr.filter { it.value == "" }.forEach { it.value = "lost" }
    for ((_, d) in start.attr.withIndex()) d.value = "lost"
    start.named("")?.value = "lost"
    for (e in start.attr) mark(e)
    start.attr.forEach(::mark)
    val f = start.attr[0].valued("lost")
    println(f.value)
}

/** No warning: put back or passed on. */
fun kept(start: StartElement): List<Attr> {
    val a = start.attr.firstOrNull() ?: return listOf()
    a.value = "a"
    start.attr[0] = a.valued("b")
    val byName = mutableMapOf<String, Attr>()
    for (x in start.attr) {
        x.value += "c"
        byName[x.name.local] = x
    }
    println(byName.values.map { it.value })
    return start.attr.map { it.valued("d") }
}

fun main() {
    val start = StartElement()
    start.attr.add(Attr())
    for (a in start.attr) a.value = "lost"
    start.attr.forEach { it.value = "lost" }
    start.attr.first { it.value == "" }.value = "lost"
    val a = start.attr[0]
    a.value = "lost"
    lost(Doc(start), start, true)
    println(start.attr[0].value == "" && start.attr[0].name.local == "")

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
    println(kept(start).size)
    println(start.attr.map { it.value })
}
