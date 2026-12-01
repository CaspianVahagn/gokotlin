interface Counter {
    var count: Int
    val label: String
        get() = "count=" + count
    fun bump() { count = count + 1 }
    private fun helper() = count * 10
    fun scaled() = helper()
}

class Simple(override var count: Int) : Counter

class Named(val n: String) : Counter {
    override var count: Int = 0
        set(v) { field = v * 2 }
    override val label: String get() = n + ":" + count
}

fun main() {
    val a: Counter = Simple(1)
    a.bump()
    a.count += 5
    println(a.label)
    println(a.scaled())
    val b = Named("n")
    b.bump()
    println(b.label)
    b.count++
    println(b.count)
}
