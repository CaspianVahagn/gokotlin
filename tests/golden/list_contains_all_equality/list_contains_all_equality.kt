// P-176 (GK-043): `containsAll` asks `contains` of every element, with the equality of `==`: a data class by its equals, a sealed interface by
// the equals of the dynamic type; Int lists stay `slices.Contains`.
sealed interface Message

data class Log(val stream: String, val text: String) : Message

data class Exit(val code: Int) : Message

class Tick(val n: Int) : Message

fun l() = Log("stdout", "x")

fun main() {
    // a data class element
    val logs = listOf(l(), Log("stderr", "y"))
    println(logs.containsAll(listOf(Log("stderr", "y"), l())))
    println(logs.containsAll(listOf(l(), Log("stderr", "x"))))
    println(logs.containsAll(emptyList()))
    println(emptyList<Log>().containsAll(listOf(l())))

    // a sealed-interface element
    val tick = Tick(1)
    val messages = mutableListOf<Message>(Exit(0), l(), tick)
    println(messages.containsAll(listOf<Message>(l(), Exit(0))))
    println(messages.containsAll(listOf<Message>(tick)))
    println(messages.containsAll(listOf<Message>(Tick(1))))
    println(messages.containsAll(listOf(l())))

    // a set argument
    println(messages.containsAll(setOf<Message>(Exit(0))))
    println(logs.containsAll(setOf(l(), Log("stderr", "y"))))
    println(logs.containsAll(setOf(Log("stderr", "z"))))
    println(listOf(1, 2, 3).containsAll(setOf(3, 1)))

    // Go's == serves Int
    println(listOf(1, 2, 3).containsAll(listOf(2, 3)))
    println(listOf(1, 2, 3).containsAll(listOf(4)))
}
