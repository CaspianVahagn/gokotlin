abstract class Node(val id: Int) {
    abstract val label: String
    protected open val weight: Int = 1
    var parent: Node? = null
    fun path(): String {
        val p = parent
        return if (p == null) label else p.path() + "/" + label
    }
    fun total(): Int = weight + id
    fun attach(p: Node): Node {
        parent = p
        return this
    }
    fun me(): Node = this
    fun twice(f: (Node) -> String): String = f(this) + f(this)
    private fun secret() = id * 2
    fun other(o: Node): Int = o.secret()
    fun count(x: Int) = x
    open fun count(x: String) = x
}

class Leaf(id: Int, override val label: String) : Node(id) {
    override val weight: Int = 5
    fun count(x: Double) = x
}

open class Mid(id: Int) : Node(id) {
    constructor() : this(99)
    override val label: String get() = "mid" + id
}

class Top : Mid {
    constructor() : super(7)
    constructor(k: Int) : super(k) { println("top " + k) }
}

fun main() {
    val l = Leaf(1, "leaf")
    val m: Node = Mid()
    l.attach(m)
    println(l.path())
    println(l.total())
    println(m.total())
    println(l.me() === l)
    println(l.twice { it.label })
    println(l.other(m))
    println(l.count(1.5))
    println(l.count("s"))
    println(Top().label)
    println(Top(4).label)
    var n: Node? = null
    n = l
    println(n == null)
    val t: Node? = Top()
    println(t is Mid)
    println(t is Leaf)
}
