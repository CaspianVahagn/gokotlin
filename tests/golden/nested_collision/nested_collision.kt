class Box {
    class Item(val id: Int)
}

class BoxItem(val label: String)

interface Source {
    class Config(val path: String)
    fun config(): Config
}

class Disk : Source {
    override fun config(): Source.Config = Source.Config("/tmp")
}

fun main() {
    println(Box.Item(1).id)
    println(BoxItem("x").label)
    println(Disk().config().path)
}
