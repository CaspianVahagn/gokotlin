// P-886: where the companion of an enum starts inside a statement: what stands in front of the entry runs or is read first
var counter = 0

fun log(s: String): Int {
    println(s)
    return s.length
}

enum class Arg { A, B; companion object { init { println("Arg") } } }
enum class Read { A, B; companion object { init { counter++ } } }
enum class Text { A, B; companion object { init { counter++ } } }
enum class Chosen { A, B; fun f() = ordinal; companion object { init { println("Chosen") } } }
enum class Skipped { A, B; companion object { init { println("Skipped") } } }
enum class Default { A, B; companion object { init { println("Default") } } }
enum class Member { A, B; companion object { init { println("Member") }; fun g(n: Int) = entries[n % 2]; var v = 0 } }
enum class Stored { A, B; companion object { init { println("Stored") } } }
enum class Loop(val n: Int) { A(1), B(2); companion object { init { println("Loop") } } }
enum class Tried { A, B; companion object { init { println("Tried") } } }
enum class Inlined { A, B; companion object { init { println("Inlined") } } }

fun take(a: Int, e: Any, b: Int) = println("take $a $e $b")

fun optional(a: Int = log("default a"), e: Default = Default.B) = println("optional $a $e")

inline fun twice(n: Int, e: Inlined, f: (Inlined) -> Int): Int {
    println("twice")
    return f(e) + n
}

fun main() {
    take(log("first"), Arg.A, log("last"))
    take(counter, Read.A, counter)
    println("$counter ${Text.A} $counter")
    println(log("condition") == 2 && Skipped.A.ordinal == 0)
    println(log("condition") == 9 && Chosen.B.f() == 1)
    optional()
    println(Member.g(log("argument")))
    Member.v = log("value")
    val table = arrayOfNulls<Stored>(2)
    table[log("i")] = Stored.A
    println(table[1])
    var i = 0
    while (i < Loop.B.n) {
        println("round $i")
        i++
    }
    val t = try {
        println("try")
        Tried.B
    } finally {
        println("finally")
    }
    println(t)
    println(twice(log("n"), Inlined.B) { it.ordinal })
}
