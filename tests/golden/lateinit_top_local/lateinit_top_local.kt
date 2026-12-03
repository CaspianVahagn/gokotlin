class Node(val label: String)

lateinit var config: String
lateinit var root: Node
lateinit var names: List<String>

fun describe(): String = "config=" + config

fun main() {
    println(::config.isInitialized)
    println(::root.isInitialized)
    try {
        println(describe())
    } catch (e: UninitializedPropertyAccessException) {
        println("caught: " + e.message)
    }
    config = "prod"
    root = Node("r")
    names = listOf("a", "b")
    println(::config.isInitialized)
    println(describe())
    println(root.label + names.size)
    config += "!"
    println(config)

    lateinit var local: String
    lateinit var node: Node
    try {
        println(local)
    } catch (e: UninitializedPropertyAccessException) {
        println("caught: " + e.message)
    }
    local = "x"
    node = Node("n")
    println(local + node.label)
    local = local + "y"
    println(local)

    lateinit var counter: String
    val show = { println("counter=" + counter) }
    counter = "late"
    show()
    counter = "later"
    show()
    try {
        lateinit var never: String
        println(never.length)
    } catch (e: Exception) {
        println(e.message)
    }
}
