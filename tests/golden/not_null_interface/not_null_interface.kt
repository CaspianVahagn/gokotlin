// P-371: `x!!` of a Kotlin interface, an open class or a class reference is a nil compare (`rt.NotNilIface`, `rt.NotNilPtr`, both inlined), not
// `rt.NotNil`, which converts its operand to an `any` and asks `reflect`. `Any?` keeps `rt.NotNil` (a typed nil pointer in an `any` is null too). The
// NullPointerException of a null operand is the same in every case.
import go.io.Reader
import go.strings.newReader

// a Go interface value may hold a typed nil pointer (null for Kotlin): it keeps rt.NotNil
fun goReader(r: Reader?): Reader = r!!
fun goThrowable(e: Throwable?): Throwable = e!!

interface Node {
    fun link(n: Node?)
    val name: String
}

open class Base(override val name: String) : Node {
    var last: Node? = null
    override fun link(n: Node?) { last = n }
    fun append(c: Node) {
        val l = last!!
        l.link(c)
    }
}

class Leaf(name: String) : Base(name)

class Holder(val leaf: Leaf?, val base: Base?, val node: Node?, val any: Any?)

fun nameOfNode(n: Node?): String = n!!.name
fun nameOfBase(b: Base?): String = b!!.name
fun nameOfLeaf(l: Leaf?): String = l!!.name
fun anyString(a: Any?): String = a!!.toString()

fun npe(label: String, f: () -> Unit) {
    try {
        f()
        println("$label: no exception")
    } catch (e: NullPointerException) {
        println("$label: NullPointerException")
    }
}

fun main() {
    val leaf = Leaf("leaf")
    val b = Base("base")
    b.last = leaf
    println(nameOfNode(leaf))
    println(nameOfBase(b))
    println(nameOfLeaf(leaf))
    println(anyString("any"))
    b.append(Leaf("next"))
    println(b.last!!.name)
    val h = Holder(leaf, b, leaf, 3)
    println(h.leaf!!.name + h.base!!.name + h.node!!.name + h.any!!)
    val empty = Holder(null, null, null, null)
    npe("interface") { nameOfNode(null) }
    npe("open class") { nameOfBase(null) }
    npe("class") { nameOfLeaf(null) }
    npe("any") { anyString(null) }
    npe("go interface") { goReader(null) }
    npe("throwable") { goThrowable(null) }
    println(goReader(newReader("x")) != null)
    println(goThrowable(IllegalStateException("e")).message)
    npe("field interface") { empty.node!!.name }
    npe("append") { Base("lonely").append(Leaf("x")); Base("lonely").last!!.name }
}
