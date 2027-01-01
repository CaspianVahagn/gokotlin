// P-886: the companion of a value class starts at the first constructor call, behind its arguments (@JvmInline) as on the JVM
var counter = 0

fun log(s: String): Int {
    println(s)
    return s.length
}

// the program of the ticket
@JvmInline
value class V(val n: Int) { companion object { init { println("V") } } }

@JvmInline
value class Arg(val n: Int) { companion object { init { println("Arg") } } }

@JvmInline
value class Default(val n: Int = log("default")) { companion object { init { println("Default") } } }

@JvmInline
value class Counted(val n: Int) { companion object { init { counter++ } } }

@JvmInline
value class Checked(val n: Int) {
    init {
        println("init $n")
    }

    companion object { private val t = log("Checked") }
}

@JvmInline
value class Made private constructor(val n: Int) {
    companion object {
        init {
            println("Made")
        }

        fun of(n: Int) = Made(n)
    }
}

@JvmInline
value class Referenced(val n: Int) { companion object { init { println("Referenced") } } }

@JvmInline
value class Nullable(val s: String) { companion object { init { println("Nullable") } } }

@JvmInline
value class Element(val n: Int) : Comparable<Element> {
    override fun compareTo(other: Element) = n - other.n

    companion object { init { println("Element") } }
}

@JvmInline
value class Quiet(val n: Int) {
    fun twice() = n * 2

    companion object { const val C = 4; init { println("Quiet") } }
}

fun show(a: Int, b: Int, c: Int) = println("$a $b $c")

fun parameter(e: Element = Element(log("argument"))) = println("parameter ${e.n}")

fun main() {
    println(V(3).n)
    println(V(4).n)
    println(Arg(log("argument")).n)
    println(Default().n)
    show(counter, Counted(1).n, counter)
    println(Checked(2).n)
    println(Made.of(log("of")).n)
    val make = ::Referenced
    println("made")
    println(make(5).n)
    var s: Nullable? = null
    println(s == null)
    s = Nullable("s")
    println(s.s)
    parameter()
    println(listOf(Element(3), Element(1)).sorted().map { it.n })
    val none: Quiet? = null
    println(none?.twice())
    println(Quiet.C)
}
