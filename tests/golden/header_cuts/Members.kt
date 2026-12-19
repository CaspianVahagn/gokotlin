package lib

// P-198b: members: a private member named by a default, nested sealed subclasses, a value class, a fun interface, an annotation class, operators,
// a generic member, a nested class, an internal class, @GoName

class Shelf(private val size: Int) {
    private val unit = "cm"
    private fun fmt(n: Int) = "$n$unit"
    fun describe(label: String = fmt(size)) = "shelf $label"
}

sealed interface Result {
    data class Ok(val v: Int) : Result
    object None : Result
    private class Hidden(val why: String) : Result
}

fun found(n: Int): Result = if (n > 0) Result.Ok(n) else Result.None

value class Meters(val m: Int) {
    operator fun plus(o: Meters) = Meters(m + o.m)
}

fun interface Check {
    fun test(n: Int): Boolean
}

annotation class Marker(val why: String)

class Grid(val w: Int) {
    class Cell(val x: Int)

    infix fun at(x: Int) = Cell(x % w)
}

internal class Hidden2 {
    fun ping() = "pong"
}

@gokotlin.GoName("MakeTag")
fun makeTag(s: String) = "#$s"

inline fun <reified T> nameOf(x: Any) = x is T
