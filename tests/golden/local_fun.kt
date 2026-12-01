fun outer(n: Int): Int {
    fun sq(x: Int) = x * x
    fun fact(k: Int): Int = if (k <= 1) 1 else k * fact(k - 1)
    val offset = 10
    fun shifted(x: Int): Int = sq(x) + offset
    fun announce(msg: String) {
        println(msg)
    }
    fun neverCalled(x: Int) = x + 1
    announce("outer")
    return shifted(n) + fact(4)
}

fun main() {
    println(outer(3))
    fun greet() {
        println("hello from a local fun")
    }
    greet()
}
