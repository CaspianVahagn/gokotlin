fun greet(n: String, g: String = "Hi") = "$g, $n"

fun scaled(a: Int, b: Int = a * 2) = a + b

fun sum(vararg xs: Int): Int {
    var total = 0
    for (i in 0 until xs.size) total += xs[i]
    return total
}

fun count(label: String, vararg names: String): Int = names.size

fun forward(vararg xs: Int): Int = sum(*xs)

fun main() {
    println(greet("A"))
    println(greet("B", "Yo"))
    println(greet(g = "Hey", n = "C"))
    println(scaled(5))
    println(scaled(5, 1))
    println(scaled(b = 1, a = 2))
    println(sum())
    println(sum(1, 2))
    val arr = intArrayOf(10, 20)
    println(sum(*arr))
    println(sum(0, *arr, 3))
    println(forward(4, 5))
    println(count("x", "a", "b", "c"))
    println(count("x"))
    val names = arrayOf("p", "q")
    println(count("y", *names))
    println(count("z", *names, "r"))
}
