// P-851: the value of an enum property that needs a local of the constructor has no place in the table of the enum, also where only an object reads the local
interface R { fun read(): Int }

enum class Block(val a: Int) {
    P(1), Q(2);

    val x: R
    init { val s = a + 1; x = object : R { override fun read() = s } }
}

enum class Initializer(val a: Int) {
    P(1), Q(2);

    val x: R = run { val s = a + 1; object : R { override fun read() = s } }
}

// the way out
fun plus(s: Int): R = object : R { override fun read() = s }

enum class Function(val a: Int) {
    P(1), Q(2);

    val x: R = plus(a + 1)
}

fun main() {
    println(Block.P.x.read() + Initializer.P.x.read() + Function.P.x.read())
}
