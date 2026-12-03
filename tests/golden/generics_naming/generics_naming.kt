// Q115 and Q128 (P-17): a generic extension is named after the receiver's class only (`List_second`); the type arguments are mangled in when two
// extensions would get the same Go name. Constructor overloads are told apart by their parameter count (`NewCell_1`), by the types only on a tie.
class Wrap<T>(val v: T)

fun <T> List<T>.second(): T = this[1]

fun <T> Wrap<T>.twice(): List<T> = listOf(v, v)

fun List<Int>.pick(): Int = this[0]

fun List<String>.pick(): String = this[0] + "!"

class Cell<A>(val a: A, val n: Int) {
    constructor(a: A) : this(a, 0)
    constructor(a: A, label: String) : this(a, label.length)

    fun describe(): String = "$a/$n"
}

fun main() {
    println(listOf("a", "b", "c").second())
    println(Wrap(4).twice().size)
    println(listOf(7, 8).pick())
    println(listOf("x").pick())
    println(Cell(1, 2).describe())
    println(Cell(3).describe())
    println(Cell(4, "four").describe())
}
