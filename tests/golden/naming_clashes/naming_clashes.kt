// P-336: naming clashes of common Kotlin patterns get readable Go names

// MK-07: a function `newNode` and the constructor of `Node` are `NewNode` both: the function keeps the name, the constructor is `NewNode_1`
class Node(val value: Int)

fun newNode(): Node = Node(0)

// MK-20: a property of a private class and a function of one name: the field is `index`, the method `Index()`
private class Ref(var index: Int) {
    fun index(): Int = index
}

// MK-06: `writeByte(Byte)` is no `io.ByteWriter` (vet spells `byte`): `WriteByte_Byte` keeps go vet quiet
class Sink {
    var total = 0
    fun writeByte(c: Byte) { total += c }
    fun readByte(): Byte = 1
}

// the canonical `UnreadByte() error` keeps its name
class Sink2 {
    var total = 0
    @Throws(Exception::class)
    fun unreadByte() { total-- }
}

// Q795: a local function and a parameter of one name
fun call(w: Sink): String {
    fun w(): String = "x"
    return w() + w.total
}

// Q795: a local function and a local value of one name
fun twice(): Int {
    val step = 3
    fun step(n: Int): Int = n * 2
    return step(step)
}

// MK-21: @Suppress on a parameter, a local and a property
fun suppressed(@Suppress("UNUSED_PARAMETER") unused: Int): Int {
    @Suppress("UNUSED_VARIABLE")
    val extra = 1
    return 2
}

@Suppress("unused")
val flag = true

fun main() {
    val n = newNode()
    val r = Ref(5)
    r.index = 6
    val s = Sink()
    s.writeByte(2)
    val s2 = Sink2()
    s2.unreadByte()
    println(s2.total)
    println(n.value + r.index() + s.total + s.readByte())
    println(call(s))
    println(twice())
    println(suppressed(1))
    println(Node(4).value)
}
