// P-886: the companion of an enum class starts at the first use of an entry or of the table, as on the JVM
fun log(s: String): Int {
    println(s)
    return s.length
}

// the program of the ticket
enum class E { A, B; companion object { init { println("E") } } }

enum class E2 {
    A, B;

    fun f() = ordinal

    companion object { val t = log("E2") }
}

enum class Discarded { A; companion object { init { println("Discarded") } } }
enum class Values { A, B; companion object { init { println("Values") } } }
enum class Entries { A, B; companion object { init { println("Entries") } } }
enum class ByName { A, B; companion object { init { println("ByName") } } }
enum class Equal { A, B; companion object { init { println("Equal") } } }
enum class Referenced { A, B; fun f() = ordinal; companion object { init { println("Referenced") } } }
enum class Tables { A, B; companion object { init { println("Tables") } } }
enum class Loops { A, B; companion object { init { println("Loops") } } }
enum class InLambda { A, B; companion object { init { println("InLambda") } } }
enum class Hidden(val s: String) { A("a"); companion object { private val t = log("Hidden") } }

// reads two other enums that start in the middle
enum class Inner { X; companion object { init { println("Inner") } } }
enum class Outer { A; companion object { init { println("Outer " + Inner.X) } } }

interface Named { val title: String }

// an entry with a body reads its companion, and the companion has an interface
enum class Shape(val sides: Int) : Named {
    SQUARE(4) { override fun double() = factor * sides },
    TRIANGLE(3) { override fun double() = sides + sides };

    override val title = name.lowercase()

    abstract fun double(): Int

    companion object : Named {
        val factor = log("sh")
        override val title = "shapes"
    }
}

// nothing of these starts anything
enum class Quiet { A, B; companion object { const val N = 5; init { println("Quiet") } } }

fun size(e: Quiet?) = e?.ordinal ?: -1

class Holder { val e = InLambda.B }

fun main() {
    println(E.A)
    println(E.B)
    println(E2.A.f())
    println("discarded")
    Discarded.A
    println("values")
    println(Values.values().size)
    println("entries")
    println(Entries.entries.size)
    println("by name")
    println(ByName.valueOf("A".also { log("argument") }))
    val none: Equal? = null
    println(none == Equal.A)
    val f = Referenced.A::f
    println("made")
    println(f())
    val values = Tables::values
    println("made")
    println(values().size)
    for (i in 0..1) for (e in Loops.entries) println("$i $e")
    val holder = { Holder() }
    println("holder")
    println(holder().e)
    println(Hidden.A.s)
    println(Outer.A)
    println(Shape.SQUARE.double())
    println(Shape.title)
    println(Shape.TRIANGLE.title)
    println(Quiet.N)
    println(size(null))
}
