class Node(val label: String)

class Holder {
    lateinit var name: String
    lateinit var node: Node
    lateinit var tags: List<String>

    fun ready(): Boolean = this::name.isInitialized
    fun hasNode() = ::node.isInitialized

    fun describe(): String {
        if (!this::tags.isInitialized) return "no tags"
        return tags.joinToString(",")
    }
}

open class Base {
    lateinit var id: String
    fun show() = "id=" + id
}

class Derived : Base()

fun main() {
    val h = Holder()
    println(h.ready())
    println(h.hasNode())
    println(h.describe())
    try {
        println(h.name)
    } catch (e: UninitializedPropertyAccessException) {
        println("caught: " + e.message)
    }
    try {
        println(h.node.label)
    } catch (e: UninitializedPropertyAccessException) {
        println("caught: " + e.message)
    }
    h.name = "ada"
    h.node = Node("n1")
    h.tags = listOf("a", "b")
    println(h.ready())
    println(h.hasNode())
    println(h.name + " " + h.node.label + " " + h.describe())
    h.tags = emptyList()
    println(h.describe().isEmpty())
    h.name = h.name + "!"
    println(h.name)

    val d = Derived()
    try {
        println(d.show())
    } catch (e: RuntimeException) {
        println("caught: " + e.message)
    }
    d.id = "7"
    println(d.show())
    try {
        println(Holder().name.length)
    } catch (e: Exception) {
        println(e.message)
    }
}
