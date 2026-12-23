// P-460: Kotlin compares a Go struct by identity, and an element of a Go slice or map of structs is a new copy at each read: what can never be the same is reported.
import go.encoding.xml.Attr
import go.encoding.xml.StartElement
import go.go.ast.Ident
import go.go.types.Info
import go.go.types.Instance
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

fun attrs(s: StartElement): List<Attr> = s.attr

fun lists(s: StartElement, a: Attr) {
    println(s.attr == s.attr)
    println(s.attr != s.attr)
    println(s.attr.equals(s.attr))
    println(s.attr.contains(a))
    println(a in s.attr)
    println(a !in s.attr)
    println(s.attr.indexOf(a))
    println(s.attr.lastIndexOf(a))
    println(s.attr.remove(a))
    s.attr -= a
    println(s.attr.containsAll(listOf(a)))
    println(listOf(a).containsAll(s.attr))
    println((s.attr - a).size)
    println((s.attr - listOf(a)).size)
    println(s.attr.count { it == a })
    assertEquals(s.attr, s.attr)
    assertContentEquals(listOf(a), s.attr)
    println(attrs(s) == attrs(s))
    println(s.attr.map { it } == s.attr.map { it })
    println(Pair(s.attr[0], 1) == Pair(s.attr[0], 1))
}

/** The value reaches the comparison through a local, a lambda, `let` and `apply`. */
fun reached(s: StartElement) {
    val place = s.attr
    println(place.contains(place[0]))
    val first = s.attr[0]
    println(s.attr.indexOf(first))
    val list: List<Attr> = s.attr
    println(list == s.attr)
    println(list.contains(s.attr[0]))
    println(s.attr.let { it.contains(it[0]) })
    s.attr.apply { println(contains(this[0])) }
    val known = { a: Attr -> a in s.attr }
    println(known(s.attr[0]))
    for (a in s.attr) println(s.attr.indexOf(a))
}

fun maps(info: Info, i: Instance, id: Ident) {
    println(info.instances == info.instances)
    println(info.instances.containsValue(i))
    println(info.instances.values.contains(i))
    println(info.instances.toList() == info.instances.toList())
    val copy: Map<Ident, Instance> = info.instances
    println(copy.values.contains(info.instances[id]!!))
}

fun main() {
    lists(StartElement(), Attr())
    reached(StartElement())
    maps(Info(), Instance(), Ident())
}
