// P-886: where a companion starts at another time than on the JVM, which the compiler says
enum class Color { RED, GREEN }

enum class State { ON, OFF; companion object { init { println("START State") } } }

// the JVM prints START State in `name`: the tables of all `when`s of a file are made together
fun name(c: Color) = when (c) {
    Color.RED -> "red"
    Color.GREEN -> "green"
}

fun name(s: State?) = when (s) {
    State.ON -> "on"
    State.OFF -> "off"
    null -> "none"
}

enum class Unit { METRE, FOOT; companion object { init { println("START Unit") } } }

@JvmInline
value class Factor(val n: Int) { companion object { init { println("START Factor") } } }

// the entries are made at program start, on the JVM at the first use of Size
enum class Size(val unit: Unit, val factor: Factor) {
    SMALL(Unit.METRE, Factor(1)), LARGE(Unit.FOOT, Factor(100));

    val other = Unit.FOOT
}

// no warning: read when it is needed, and by name
enum class Late(val n: Int) {
    A(1);

    val state get() = State.ON
    val text by lazy { State.OFF.name + State.OFF.ordinal }
}

fun main() {
    println("main")
    println(name(Color.RED))
    println(name(State.ON))
    println(Size.LARGE.unit)
    println(Size.SMALL.factor.n)
    println(Size.SMALL.other)
    println(Late.A.state)
    println(Late.A.text)
}
