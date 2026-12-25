package lib

fun scene(block: Scene.() -> Unit): Scene = Scene().apply(block)

class Scene {
    val items = ArrayList<String>()
    fun add(s: String) { items.add(s) }
}

fun Scene.group(name: String, block: Scene.() -> Unit) {
    add(name)
    block()
}

class Tank {
    fun cannon(power: Int, block: () -> Unit) { repeat(power) { block() } }
    val cannon: String = "big"
}

interface Gun {
    val barrel: String
    fun barrel(block: () -> Unit)
}

class Rifle : Gun {
    override val barrel = "rifled"
    override fun barrel(block: () -> Unit) = block()
}

class Mortar : Gun {
    override fun barrel(block: () -> Unit) { block(); block() }
    override val barrel get() = "smooth"
}

open class Weapon { val barrel = "long" }

class Sniper : Weapon() {
    fun barrel(block: () -> Unit) = block() // the property is inherited
}
