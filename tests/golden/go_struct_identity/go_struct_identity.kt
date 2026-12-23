// P-460: comparisons of the structs of a Go slice that work stay as they are; one that a function makes of its parameters is warned about at the call.
import go.encoding.xml.Attr
import go.encoding.xml.StartElement
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

fun element(): StartElement {
    val s = StartElement()
    for (n in listOf("a", "b", "c")) {
        val a = Attr()
        a.value = n
        s.attr.add(a)
    }
    return s
}

fun has(xs: List<Attr>, a: Attr): Boolean = xs.contains(a)

fun <T> hasAny(xs: List<T>, a: T): Boolean = a in xs

fun hasDeep(xs: List<Attr>, a: Attr): Boolean = has(xs, a)

class Seen {
    private val all = mutableListOf<Attr>()

    fun add(a: Attr): Boolean {
        if (a in all) return false
        all.add(a)
        return true
    }
}

fun push(xs: MutableList<Attr>, a: Attr) {
    xs.add(a)
}

/** A list is a copy once: its own elements are found in it. */
fun snapshot(s: StartElement) {
    val l: List<Attr> = s.attr
    println(l == l)
    println(l.contains(l[0]))
    println(l.indexOf(l.first { it.value == "b" }))
    println((l - l[0]).size)
    println(l.containsAll(l.filter { it.value != "a" }))
    println(l.sortedByDescending { it.value }.reversed() == l)
    println(l.associateBy { it.value }["c"]!! in l)
    var last: Attr? = null
    for (a in l) last = a
    println(l.indexOf(last!!))
    assertEquals(l, l)
    assertContentEquals(l, l.toList())
    val known = { a: Attr -> a in l }
    println(known(l[1]))
}

/** A list that others change, or that has elements of another origin, may hold the element. */
fun mixed(s: StartElement) {
    val l = s.attr.toMutableList()
    val a = Attr()
    push(l, a)
    println(l.indexOf(a))
    val other = l
    val b = Attr()
    other.add(b)
    println(l.contains(b))
    val seen = Seen()
    val first = s.attr[0]
    println(seen.add(first))
    println(seen.add(first))
}

/** What needs no identity: members, an empty list, null. */
fun members(s: StartElement) {
    println(s.attr.any { it.value == "b" })
    println(s.attr.indexOfFirst { it.value == "c" })
    println(s.attr.map { it.value } == s.attr.map { it.value })
    println(StartElement().attr == listOf<Attr>())
    assertEquals(emptyList(), StartElement().attr)
    println(s.attr.getOrNull(7) == null)
}

fun main() {
    val s = element()
    snapshot(s)
    mixed(s)
    members(s)
    val l: List<Attr> = s.attr
    println(has(l, l[0]))
    println(hasAny(l, l[1]))
    println(hasDeep(l, l[2]))
    println(has(s.attr, s.attr[0]))
    println(hasAny(s.attr, s.attr[1]))
    println(hasDeep(l, s.attr[2]))
}
