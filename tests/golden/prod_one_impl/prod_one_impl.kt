// P-401 (ADR-0057 kind (b)): in a `gokt build --prod` compile a call on a receiver whose class has one implementation in the program is a direct call of it

interface Shape {
    val name: String
    fun area(): Int
    fun scaled(by: Int): Int
}

class Square(private val side: Int) : Shape {
    override val name: String get() = "square"
    override fun area(): Int = side * side
    override fun scaled(by: Int): Int = side * by
}

// an abstract class whose one subclass is final: its calls are direct too
abstract class Counter {
    abstract fun next(): Int
    fun twice(): Int = next() + next()
}

class Up : Counter() {
    private var n = 0
    override fun next(): Int { n++; return n }
}

// an object is the one implementation
interface Clock {
    fun now(): Long
}

object Fixed : Clock {
    override fun now(): Long = 42L
}

private fun factor(): Int {
    println("factor")
    return 3
}

fun describe(s: Shape, c: Counter, clock: Clock): String {
    val k = 2
    // a constant or local argument: direct
    val a = s.scaled(k) + s.area()
    // an argument that is a call: evaluated before a nil receiver panics in the interface call, so it stays an interface call
    val b = s.scaled(factor())
    // `twice` is final in Counter: the self call in it is not rewritten, the call on `c` is
    return "${s.name} $a $b ${c.next()} ${c.twice()} ${clock.now()}"
}

fun main() {
    println(describe(Square(3), Up(), Fixed))
}
