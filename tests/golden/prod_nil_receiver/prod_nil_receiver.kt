// P-401 (Q991): a direct call on a nil receiver fails as the interface call does, with the NullPointerException of the nil dereference,
// after the arguments are evaluated; a typed nil pointer is not involved (Kotlin makes null as the nil interface)

interface Greeter {
    fun greet(who: String): String
}

class Hello : Greeter {
    override fun greet(who: String): String = "hello $who"
}

abstract class Base {
    init {
        // the open member runs before the subclass has initialised its properties: `g` is still null (on the JVM too)
        try {
            println(run())
        } catch (e: NullPointerException) {
            println("caught: ${e.message}")
        }
    }

    abstract fun run(): String
}

class Leaky : Base() {
    private val g: Greeter = Hello()
    private val who = "world"

    // a local argument: direct (`g.(*Hello)` of a nil `g` is the NullPointerException of the interface call)
    override fun run(): String = g.greet("x")

    fun again(): String = g.greet(name())

    private fun name(): String {
        println("argument first")
        return who
    }
}

fun main() {
    val l = Leaky()
    println(l.run())
    println(l.again())
}
