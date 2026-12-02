enum class Loud(val text: String, val weight: Int) {
    ONE("one", 1),
    TWO("two", 2),
    THREE;

    val shout = text.uppercase() + "!"

    constructor() : this("three", 3) {
        println("secondary " + text)
    }

    init {
        println("created " + text + " " + weight)
    }

    fun describe() = text + ":" + weight + ":" + shout
}

enum class Quiet(val code: Int) {
    A(1), B(2);

    init {
        val doubled = code * 2
        println("quiet " + name + " " + doubled)
    }
}

fun main() {
    println(Loud.ONE.text)
    for (l in Loud.entries) println(l.describe())
    println(Quiet.B.code)
}
