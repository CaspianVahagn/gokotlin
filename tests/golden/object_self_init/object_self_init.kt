object Registry {
    fun size() = 3
    val total = Registry.size() * 2
}

object Fine {
    fun size() = 3
    val total = size() * 2
}

object Self {
    var count = 1
    val seen = Self.count + 10
    val copy: Self = Self
    fun probe() = if (copy === Self) "same" else "other"
}

object Sees {
    val first = 1
    val snapshot = Sees.peek()
    val second = 2
    fun peek() = first * 100 + second
}

fun main() {
    println(Registry.total)
    println(Fine.total)
    println(Self.seen)
    println(Self.probe())
    println(Sees.snapshot)
    println(Sees.second)
}
