// P-369: `x as T`, `x is T` and `x as? T` of a class or an interface are Go's own assertion: `rt.As`, `rt.Is` and `rt.AsOrNil` are the plain `x.(T)` and are inlined
// (the .escape pins), `val t = x as? T` of an `Any` or an interface is the comma-ok assertion of the site, and a failed `as` is the same ClassCastException
// (NullPointerException for null) as before. A type parameter or ByteArray target keeps the `[]byte` view of P-235 (`rt.AsView`, `rt.IsView`, `rt.AsOrNilView`).
interface Node {
    val next: Node?
}

class Text(var v: Int) : Node {
    override val next: Node? = null
}

class Other : Node {
    override val next: Node? = null
}

fun asCast(n: Node): Text = n as Text
fun asAny(n: Any): Text = n as Text
fun asOpt(n: Any): Node? = n as? Node
fun asOptClass(n: Any): Text? = n as? Text
fun asNullable(n: Any?): Text = n as Text
fun isText(n: Node?): Boolean = n is Text
fun isNode(n: Any): Boolean = n is Node
fun bind(n: Any): Int {
    val t = n as? Text
    return t?.v ?: -1
}

inline fun <reified T> castTo(x: Any): T = x as T
inline fun <reified T> isOf(x: Any): Boolean = x is T

fun report(label: String, f: () -> Any?) {
    try {
        println("$label: ${f()}")
    } catch (e: ClassCastException) {
        println("$label: ClassCastException ${e.message}")
    } catch (e: NullPointerException) {
        println("$label: NullPointerException ${e.message}")
    }
}

fun main() {
    val text = Text(3)
    report("as") { asCast(text).v }
    report("as wrong class") { asCast(Other()) }
    report("any as") { asAny(text).v }
    report("any as wrong") { asAny("s") }
    report("null as") { asNullable(null) }
    report("as? iface") { asOpt(text) === text }
    report("as? iface miss") { asOpt(5) }
    report("as? class") { asOptClass(text)?.v }
    report("as? class miss") { asOptClass(Other()) }
    report("is class") { isText(text) }
    report("is class miss") { isText(Other()) }
    report("is null") { isText(null) }
    report("is iface") { isNode(text) }
    report("is iface miss") { isNode("x") }
    report("bind") { bind(text) }
    report("bind miss") { bind("x") }
    report("reified as") { castTo<Text>(text).v }
    report("reified as miss") { castTo<Text>(Other()) }
    report("reified is") { isOf<Text>(text) }
    report("reified is miss") { isOf<Text>("x") }
    val bytes: Any = byteArrayOf(1, 2)
    report("bytes") { (castTo<ByteArray>(bytes)).size }
    report("bytes is") { isOf<ByteArray>(bytes) }
}
