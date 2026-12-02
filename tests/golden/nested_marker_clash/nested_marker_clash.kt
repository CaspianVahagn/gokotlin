open class Box {
    open class Item(val id: Int)
}

open class BoxItem(val label: String)

class SubNested(id: Int) : Box.Item(id)

class SubTop(label: String) : BoxItem(label)

fun kind(x: Any): String = when (x) {
    is Box.Item -> "nested"
    is BoxItem -> "top"
    else -> "other"
}

fun main() {
    println(kind(SubNested(1)))
    println(kind(SubTop("a")))
    println(kind(Box.Item(2)))
    println(kind(BoxItem("b")))
    println(kind(3))
}
