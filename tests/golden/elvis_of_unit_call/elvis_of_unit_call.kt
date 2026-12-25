// P-545: `x?.let { f() } ?: g()` of `Unit` calls, whose value nobody uses, is an `if`
fun other() = println("other")

fun run(f: (() -> Unit)?) {
    f?.let { it() } ?: other()
}

class Box(val name: String?) {
    fun show() {
        name?.let { println(it) } ?: println("no name")
    }
}

fun main() {
    run { println("f") }
    run(null)
    Box("a").show()
    Box(null).show()
    val box: Box? = null
    box?.name?.let { println(it) } ?: other()
    if (box == null) {
        box?.show() ?: other()
    }
}
