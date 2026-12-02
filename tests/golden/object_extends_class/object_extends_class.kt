abstract class Greeter(val greeting: String) {
    abstract fun name(): String
    open fun greet(): String = greeting + ", " + name()
}

object World : Greeter("Hello") {
    override fun name(): String = "world"
    override fun greet(): String = super.greet() + "!"
}

open class Counter(val start: Int) {
    var count = start
    open fun next(): Int {
        count++
        return count
    }
}

object Ticks : Counter(10) {
    override fun next(): Int = super.next() * 2
}

fun describe(g: Greeter): String = g.greet()

fun main() {
    println(World.greet())
    println(describe(World))
    println(Ticks.next())
    println(Ticks.next())
    println(Ticks.start)
    val c: Counter = Ticks
    println(c.next())
    println(c is Counter)
}
