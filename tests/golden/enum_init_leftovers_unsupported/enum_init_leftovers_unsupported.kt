// P-359: enum tables that Go cannot initialise. A value that reads its own table through a member or a getter is a Go initialization cycle (Kotlin reads the property
// before it is set there); an initialiser that needs statements has no place in a table. Each is reported once, at the value

var calls = 0

fun next(): Int {
    calls++
    return calls
}

// a table that reads itself through a member function (Q842)
enum class Label(val n: Int) {
    A(1),
    B(2);

    val label: String = describe()

    fun describe() = "n=$n label=$label"
}

// the same where the initialiser is a package variable of each entry (an argument runs code, Q848)
enum class Ordered(val n: Int) {
    A(next()),
    B(next());

    val label: String = describe()

    fun describe() = "n=$n label=$label"
}

// a table that reads itself through a property with a getter (Q842)
enum class Getter(val n: Int) {
    A(1),
    B(2);

    val a: Int = b0 + 1
    val b0: Int get() = a
}

// initialisers that need statements: an inlined collection call, an `if` as a value
enum class Stm(val n: Int) {
    A(1),
    B(2);

    val total = listOf(1, 2).map { it * n }.sum()
    val pick = if (calls > 0) "x" else "y"
}

fun main() {
    println(Label.A.label + Ordered.A.label + Getter.A.a + Stm.A.total + Stm.A.pick)
}
