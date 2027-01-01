// P-886: an argument of an entry that reads the entry that is not there yet (JVM: a NullPointerException, or the text "null")
fun next(): Int = E.A.ordinal + 1

enum class E(val n: Int) {
    A(next());

    companion object {
        init {
            println("START " + A.n)
        }
    }
}

fun text(): String = "text of " + F.A

enum class F(val s: String) {
    A(text()), B("b");

    companion object {
        init {
            println("START " + B.s)
        }
    }
}

fun main() {
    println(E.A.n)
    println(F.A.s)
}
