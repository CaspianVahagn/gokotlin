// P-461: a function value made for the comparison equals no other value in Go, and Go has no `==` of funcs: both are reported, never a silent false.
class Bus {
    fun on(n: Int) {}

    fun off(listeners: MutableList<(Int) -> Unit>) {
        listeners.remove(::on)
        listeners.remove(this::on)
    }
}

object Registry {
    fun on(n: Int) {}
}

fun two(n: Int, m: Int = 2): Int = n + m

fun main() {
    val bus = Bus()
    val listeners = mutableListOf<(Int) -> Unit>(bus::on)
    println(listeners.contains(bus::on))
    println(listeners.indexOf(Registry::on))
    println(listeners.lastIndexOf(bus::on))
    println(listeners - bus::on)

    val adapted = listOf<(Int) -> Int>()
    println(adapted.contains(::two))

    val f = { n: Int -> n + 1 }
    val wider: List<(Int) -> Any> = listOf(f)
    println(wider.contains(f))

    val any: Any = f
    println(any == bus::on)
    println(any.equals(bus::on))

    val g = { n: Int -> n + 2 }
    println(f == g)
    println(f === g)
    println(mapOf("f" to f).containsValue(f))
}
