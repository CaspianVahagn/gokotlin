// P-176 (GK-043): `contains` / `in` / `!in` compare the elements with the equality of `==`: a data class by its equals, a sealed interface by the
// equals of the dynamic type, a class without equals by identity; Int / String / enum lists stay `slices.Contains`.
sealed interface Message

data class Log(val stream: String, val text: String) : Message

data class Exit(val code: Int) : Message

class Tick(val n: Int) : Message

enum class Level { LOW, HIGH }

fun l() = Log("stdout", "x")

fun <T> has(xs: List<T>, x: T): Boolean = xs.contains(x)

fun main() {
    // a data class element
    val logs = listOf(l())
    println(logs.contains(l()))
    println(l() in logs)
    println(Log("stderr", "x") in logs)
    println(Log("stderr", "x") !in logs)
    println(emptyList<Log>().contains(l()))

    // a sealed-interface element: the equals of the dynamic type, identity for a class without one
    val tick = Tick(1)
    val messages: List<Message> = listOf(Exit(0), l(), tick)
    println(messages.contains(l()))
    println(Exit(0) in messages)
    println(Exit(1) in messages)
    println(tick in messages)
    println(Tick(1) in messages)
    val mutable = mutableListOf<Message>(l())
    mutable.add(Exit(2))
    println(mutable.contains(Exit(2)))
    println(mutable.contains(Exit(3)))

    // a nullable element
    val maybe = listOf<Log?>(null, l())
    println(maybe.contains(l()))
    println(maybe.contains(null))
    println(listOf<Log?>(l()).contains(null))
    val boxed = listOf<Int?>(1000, null)
    println(boxed.contains(1000))

    // a type parameter: whatever the caller's element type is
    println(has(logs, l()))
    println(has(listOf(1, 2), 2))

    // an Array and a Sequence
    val array = arrayOf<Message>(l(), Exit(4))
    println(Exit(4) in array)
    println(Exit(5) in array)
    println(sequenceOf(l(), l()).contains(l()))

    // Double compares by its bits, as Kotlin's equals: NaN is in the list, -0.0 is not 0.0
    val zero = 0.0
    val nan = zero / zero
    println(listOf(nan).contains(nan))
    println(listOf(zero).contains(-zero))

    // a list element compares by its elements
    println(listOf(listOf(1, 2)).contains(listOf(1, 2)))

    // an open class: a subclass may have an equals
    val shapes = listOf<Shape>(Circle(1))
    println(Circle(1) in shapes)
    println(Shape() in shapes)

    // a list shared by a class (`*[]Log`)
    val inbox = Inbox()
    inbox.items.add(l())
    println(inbox.has(l()))

    // Go's == serves Int, String, enum and identity (a final class without equals)
    println(listOf(1, 2, 3).contains(2))
    println("b" in listOf("a", "b"))
    println(Level.HIGH in listOf(Level.LOW))
    val ticks = listOf(tick)
    println(tick in ticks)
    println(Tick(1) in ticks)
}

open class Shape

class Circle(val r: Int) : Shape() {
    override fun equals(other: Any?): Boolean = other is Circle && other.r == r
    override fun hashCode(): Int = r
}

class Inbox {
    val items = mutableListOf<Log>()
    fun has(x: Log): Boolean = x in items
}
