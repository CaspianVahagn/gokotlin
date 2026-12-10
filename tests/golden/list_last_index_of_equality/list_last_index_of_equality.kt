// P-176 (GK-043): `lastIndexOf` compares the elements with the equality of `==` (`rt.ListLastIndexOf`); Int / String lists use `rt.LastIndex`,
// Go's `==` from the end.
sealed interface Message

data class Log(val stream: String, val text: String) : Message

data class Exit(val code: Int) : Message

class Tick(val n: Int) : Message

fun l() = Log("stdout", "x")

fun <T> lastPosition(xs: List<T>, x: T): Int = xs.lastIndexOf(x)

fun main() {
    // a data class element: the last equal one
    val logs = listOf(l(), Log("stderr", "y"), l(), Log("stderr", "y"))
    println(logs.lastIndexOf(l()))
    println(logs.lastIndexOf(Log("stderr", "x")))
    println(emptyList<Log>().lastIndexOf(l()))

    // a sealed-interface element
    val tick = Tick(1)
    val messages: List<Message> = listOf(l(), Exit(0), tick, l())
    println(messages.lastIndexOf(l()))
    println(messages.lastIndexOf(Exit(0)))
    println(messages.lastIndexOf(tick))
    println(messages.lastIndexOf(Tick(1)))
    val mutable = mutableListOf<Message>(Exit(1), Exit(1))
    mutable.add(Exit(2))
    println(mutable.lastIndexOf(Exit(1)))

    // a nullable element
    val maybe = listOf<Log?>(null, l(), null)
    println(maybe.lastIndexOf(null))
    println(maybe.lastIndexOf(l()))

    // a type parameter
    println(lastPosition(logs, l()))
    println(lastPosition(listOf(1, 2, 1), 1))

    // an Array
    val array = arrayOf<Message>(l(), Exit(3), l())
    println(array.lastIndexOf(l()))
    println(arrayOf("a", "b", "a").lastIndexOf("a"))

    // Go's == from the end for Int and String
    println(listOf(1, 2, 3, 2).lastIndexOf(2))
    println(listOf("a", "b").lastIndexOf("c"))
}
