// P-176 (GK-043): `indexOf` compares the elements with the equality of `==`: a data class by its equals, a sealed interface by the equals of the
// dynamic type, a class without equals by identity; Int / String lists stay `slices.Index`.
sealed interface Message

data class Log(val stream: String, val text: String) : Message

data class Exit(val code: Int) : Message

class Tick(val n: Int) : Message

fun l() = Log("stdout", "x")

fun <T> position(xs: List<T>, x: T): Int = xs.indexOf(x)

fun main() {
    // a data class element: the first equal one
    val logs = listOf(Log("stderr", "y"), l(), l())
    println(logs.indexOf(l()))
    println(logs.indexOf(Log("stderr", "x")))
    println(emptyList<Log>().indexOf(l()))

    // a sealed-interface element
    val tick = Tick(1)
    val messages: List<Message> = listOf(Exit(0), l(), tick)
    println(messages.indexOf(l()))
    println(messages.indexOf(Exit(0)))
    println(messages.indexOf(tick))
    println(messages.indexOf(Tick(1)))
    val mutable = mutableListOf<Message>()
    mutable.add(Exit(1))
    mutable.add(Exit(2))
    println(mutable.indexOf(Exit(2)))

    // a nullable element
    val maybe = listOf<Log?>(l(), null)
    println(maybe.indexOf(null))
    println(maybe.indexOf(l()))

    // a type parameter
    println(position(logs, l()))
    println(position(listOf("a", "b"), "b"))

    // an Array
    val array = arrayOf<Message>(Exit(3), l())
    println(array.indexOf(l()))
    println(array.indexOf(Exit(4)))
    println(arrayOf(5, 6).indexOf(6))

    // Go's == serves Int and String
    println(listOf(1, 2, 3).indexOf(3))
    println(listOf("a", "b").indexOf("c"))
}
