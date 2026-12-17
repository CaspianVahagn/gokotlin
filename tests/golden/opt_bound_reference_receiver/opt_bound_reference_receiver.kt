// P-364 (Q863): a bound reference to a member with an `rt.Opt` result evaluates its receiver once, when the reference is made, as Kotlin does.
// The receiver `next()` has a side effect, so its effect is printed once for the two calls of the reference; a `var` holder whose reference is
// taken and then reassigned keeps calling the old receiver.

value class Segment(val start: Int, val stop: Int)

class Finder(val name: String, val base: Int) {
    // a nullable value-class result: `rt.Opt[Segment]` in the Go signature
    fun find(k: Int): Segment? = if (k >= base) Segment(base, k) else null
}

var counter = 0

fun next(): Finder {
    counter++
    println("next $counter")
    return Finder("f$counter", counter)
}

class Holder {
    var current = Finder("first", 1)
}

fun main() {
    // the receiver is evaluated once, when the reference is made: "next 1" once, then the two calls
    val f = next()::find
    println(f(5)?.stop)
    println(f(7)?.stop)

    // a `var` receiver read when the reference is made; reassigning the holder does not change the reference
    val holder = Holder()
    val g = holder.current::find
    holder.current = Finder("second", 100)
    println(g(3)?.stop)
    println(holder.current.find(3)?.stop)
}
