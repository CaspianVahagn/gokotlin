// P-443: a Go slice field whose elements Go holds in another form than Kotlin: structs by value (`[]xml.Attr`), `[][]byte`, `[]uint32`. `add`, `add(i, v)`, `xs[i] = v` and
// `addAll` convert the element as an argument is converted (`append(start.Attr, *a)`); a read hands out Kotlin's element, a copy for a struct, but for a member at the element.
import go.bytes.Buffer
import go.crypto.tls.Certificate
import go.debug.macho.Dysymtab
import go.encoding.xml.Attr
import go.encoding.xml.StartElement
import go.encoding.xml.newEncoder

fun attr(name: String, value: String): Attr {
    val a = Attr()
    a.name.local = name
    a.value = value
    return a
}

fun text(start: StartElement): String {
    val out = Buffer()
    val enc = newEncoder(out)
    enc.encodeToken(start)
    enc.encodeToken(start.end())
    enc.flush()
    return out.string()
}

/** A snapshot: a read-only list of Kotlin's elements. */
fun names(attrs: List<Attr>): String = attrs.joinToString(",") { it.name.local }

class Link(val start: StartElement) {
    fun with(name: String, value: String): Link {
        start.attr.add(attr(name, value))
        return this
    }
}

fun next(start: StartElement): Attr {
    start.attr.add(attr("first", "1"))
    return attr("second", "2")
}

fun structs() {
    val start = StartElement()
    start.name.local = "a"
    val href = attr("href", "/")
    start.attr.add(href)
    href.value = "not seen: the slice has a copy"
    start.attr.add(0, attr("id", "top"))
    start.attr += attr("rel", "next")
    start.attr.addAll(listOf(attr("x", "1"), attr("y", "2")))
    start.attr.addAll(arrayOf(attr("z", "3")))
    println(text(start))

    start.attr[0] = attr("id", "bottom")
    start.attr[1].value = "/index"
    start.attr.last().value = "9"
    start.attr[2].apply { value = "prev" }
    start.attr.removeAt(3)
    println(text(start))

    val copy = start.attr[0]
    copy.value = "changed"
    println("${start.attr[0].value} ${copy.value}")
    start.attr[0] = copy
    val first = start.attr[0]
    start.attr[0] = start.attr[1]
    start.attr[1] = first
    for (a in start.attr) print("${a.name.local}=${a.value} ")
    println()
    for ((i, a) in start.attr.withIndex()) if (i == 1) println(a.name.local)
    println(start.attr.map { it.value })
    println(names(start.attr))
    println(start.attr.firstOrNull { it.name.local == "y" }?.value)
    println("${start.attr.size} ${start.attr.isEmpty()} ${start.attr.lastIndex}")

    val attrs = start.attr // the same Go slice under another name
    attrs.clear()
    attrs.add(attr("only", "one"))
    println(text(start))

    val other = StartElement()
    other.name.local = "b"
    other.attr.addAll(start.attr)
    other.attr = start.attr.sortedBy { it.value }.toMutableList()
    start.attr[0].value = "two"
    println(text(Link(other).with("k", "v").start))
}

fun order() {
    val start = StartElement()
    start.name.local = "o"
    start.attr.add(next(start)) // the call runs first, its `add` stays
    println(text(start))
}

class Doc(var root: StartElement?)

fun safeCalls(doc: Doc?) {
    doc?.root?.attr?.add(attr("safe", "1"))
    println(doc?.root?.attr?.size)
    println(doc?.root?.attr?.map { it.name.local })
}

fun Attr.valued(v: String): Attr {
    value = v
    return this
}

fun mark(a: Attr) {
    a.value += "!"
}

/** An element that only the compiler's own variables hold is the element: the write reaches Go. */
fun writesThrough(doc: Doc?, start: StartElement, first: Boolean) {
    doc?.root?.attr?.get(0)?.value = "get"
    doc?.root?.attr?.first()?.name?.local = "first"
    doc?.root?.attr?.getOrNull(1)?.let { it.value = "let" }
    doc?.root?.attr?.lastOrNull()?.apply { value = "apply" }
    println(text(start))
    start.attr.first().value += "+"
    start.attr.getOrNull(1)!!.also { it.value += "also" }
    (start.attr.getOrNull(9) ?: start.attr.last()).value = "elvis"
    (if (first) start.attr[0] else start.attr[1]).name.space = "ns"
    start.attr.firstOrNull()?.valued("fluent")
    mark(start.attr[1])
    println(text(start))
}

fun bytesAndNumbers() {
    val cert = Certificate()
    cert.certificate.add("leaf".encodeToByteArray())
    cert.certificate.addAll(listOf("mid".encodeToByteArray(), "root".encodeToByteArray()))
    cert.certificate[1] = "intermediate".encodeToByteArray()
    println(cert.certificate.map { it.decodeToString() })
    println(cert.certificate[0].size)

    val table = Dysymtab()
    val n: UInt = 7u
    table.indirectSyms.add(n)
    table.indirectSyms.add(0, 9u)
    table.indirectSyms += listOf(3u, 5u)
    table.indirectSyms[3] = n + 1u
    table.indirectSyms.sort()
    println("${table.indirectSyms} ${table.indirectSyms[0] + 1u} ${n in table.indirectSyms}")
    var sum = 0u
    for (s in table.indirectSyms) sum += s
    println(sum)
}

fun main() {
    structs()
    order()
    safeCalls(Doc(StartElement()))
    safeCalls(Doc(null))
    safeCalls(null)
    val start = StartElement()
    start.name.local = "w"
    for (n in listOf("a", "b", "c")) start.attr.add(attr(n, n))
    writesThrough(Doc(start), start, true)
    bytesAndNumbers()
}
