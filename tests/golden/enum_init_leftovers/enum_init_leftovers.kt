// P-359: what was left of the enum initialisation. Every enum below is touched first in main, in declaration order, so the output is Kotlin's (an enum is made when
// it is first used there; here at program start, entry by entry)

var calls = 0

fun tick(tag: String): Int {
    calls++
    println("tick $tag $calls")
    return calls
}

// Q848: a body initialiser that reads a var runs per entry, right after the entry's arguments: 1, 2 (not 2, 2)
enum class At(val n: Int) {
    A(tick("at.a")),
    B(tick("at.b"));

    val at = calls
}

// Q848: two initialisers that run code, no argument that does: x and y of A, then x and y of B (not x for every entry, then y)
enum class Two(val label: String) {
    A("a"),
    B("b");

    val x = tick("two.x.$label")
    val y = tick("two.y.$label")
}

// Q848: an initialiser that reads the entry's own effectful argument and an earlier initialiser of the entry, a `var` set again later, a pure initialiser between them
enum class Own(val n: Int) {
    A(tick("own.a")),
    B(tick("own.b"));

    val id = tick("own.id") * 100
    val pure = n * 2
    val sum = id + n + calls
    var seen = calls
}

// Q848 next to the P-355 machinery: an entry body, an entry made by a secondary constructor whose this(...) runs code, a pure entry
enum class Shape(val sides: Int) {
    TRIANGLE(tick("shape.triangle")) {
        override fun describe() = "triangle $sides $made"
    },
    SQUARE(4),
    PENTA("5");

    val made = calls

    constructor(text: String) : this(tick("shape." + text) + text.toInt())

    open fun describe() = "$name $sides $made"
}

// Q848: a body property whose value runs code read by a later entry's argument: the argument reads the entry's variable (was a Go initialization cycle, P-355)
enum class Shout(val s: String) {
    A("a"),
    B("y" + tick("shout.b") + A.loud);

    val loud = s.uppercase() + tick("shout.loud.$s")
}

// Q849: a lambda argument with a `try`, one with an inlined collection call, a lambda initialiser with one
enum class Op(val f: (Int) -> Int) {
    SAFE({ x -> try { 10 / x } catch (e: ArithmeticException) { -1 } }),
    SUM({ x -> listOf(1, 2).map { it * x }.sum() }),
    TWICE({ x -> x * 2 });

    val g: (Int) -> Int = { y -> listOf(y, 3).map { it + 1 }.sum() }
}

// Q842: arguments that read a property of an earlier entry and run nothing: the table holds the entry's value ("a!", not a read of its own table)
enum class Ref(val s: String) {
    A("a"),
    B(A.s + "!"),
    C(B.s + "?");
}

enum class Num(val n: Long) {
    A(1),
    B(A.n + 1),
    C(B.n * 3);
}

// Q842: two tables that read each other through B's arguments
enum class Swap(val a: Int, val b: Int) {
    A(1, 2),
    B(A.b, A.a);
}

// Q842: an argument that runs nothing and reads the variable of an earlier entry
enum class Mixed(val s: String) {
    A("m" + tick("mixed.a")),
    B(A.s + "!");
}

fun main() {
    val touched = listOf<Any>(At.A, Two.A, Own.A, Shape.SQUARE, Shout.A, Op.SAFE, Ref.A, Num.A, Swap.A, Mixed.A)
    println("main ${touched.size} $calls")
    for (e in At.entries) println("${e.name} ${e.n} at ${e.at}")
    for (e in Two.entries) println("${e.name} x ${e.x} y ${e.y}")
    Own.A.seen = -1
    for (e in Own.entries) println("${e.name} n ${e.n} id ${e.id} pure ${e.pure} sum ${e.sum} seen ${e.seen}")
    for (e in Shape.entries) println(e.describe())
    for (e in Shout.entries) println("${e.name} ${e.s} ${e.loud}")
    for (e in Op.entries) println("${e.name} ${e.f(0)} ${e.f(5)} ${e.g(1)}")
    for (e in Ref.entries) println("${e.name} ${e.s}")
    for (e in Num.entries) println("${e.name} ${e.n}")
    for (e in Swap.entries) println("${e.name} ${e.a} ${e.b}")
    for (e in Mixed.entries) println("${e.name} ${e.s}")
}
