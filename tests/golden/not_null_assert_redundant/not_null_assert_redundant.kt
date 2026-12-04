// P-67: `!!` on a value that is known to be non-null is a warning in the frontend and the value itself in Go
class Failure(val message: String?)

fun check(cond: Boolean, text: String) {
    println("$cond $text")
}

fun describe(f: Failure) {
    if (f.message != null) {
        check(f.message!!.contains("x"), f.message!!)
    }
}

fun main() {
    describe(Failure("box"))
    val name: String? = "kotlin"
    val s = name ?: ""
    println(s!!.length)
    val t: String = "abc"
    println(t!!)
    val n = 5
    println(n!! + 1)
    val xs = listOf(1, 2)
    println(xs!!.size)
}
