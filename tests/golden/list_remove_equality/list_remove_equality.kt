// P-176 (GK-043): `remove(element)`, `-=` and `-` remove the first element equal by `==`: a data class by its equals, a sealed interface by the
// equals of the dynamic type, a class without equals by identity.
sealed interface Message

data class Log(val stream: String, val text: String) : Message

data class Exit(val code: Int) : Message

class Tick(val n: Int) : Message {
    override fun toString(): String = "Tick($n)"
}

fun l() = Log("stdout", "x")

fun main() {
    // a data class element: `remove` reports whether it found one and removes only the first
    val logs = mutableListOf(l(), Log("stderr", "y"), l())
    println(logs.remove(l()))
    println(logs)
    println(logs.remove(Log("stderr", "x")))
    println(logs.size)
    logs -= Log("stderr", "y")
    println(logs)

    // a sealed-interface element
    val tick = Tick(1)
    val messages = mutableListOf<Message>(Exit(0), l(), tick)
    println(messages.remove(Tick(1)))
    println(messages.remove(tick))
    println(messages.remove(l()))
    println(messages)

    // a nullable element
    val maybe = mutableListOf<Log?>(l(), null, l())
    println(maybe.remove(null))
    println(maybe)

    // `-` of an element and of a list: a new list
    val all: List<Message> = listOf(l(), Exit(1), l())
    println(all - l())
    println(all - listOf<Message>(l()))
    println(all - listOf<Message>(Exit(2)))

    // an Int list: `remove` takes the element, `removeAt` the index
    val numbers = mutableListOf(3, 1, 2)
    println(numbers.remove(1))
    numbers.removeAt(0)
    println(numbers)
}
