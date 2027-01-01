// P-886: a companion of an enum or of a value class that fails: the first use throws ExceptionInInitializerError, each later one NoClassDefFoundError
fun boom(s: String): Int {
    println("boom $s")
    throw IllegalStateException(s)
}

enum class E { A, B; companion object { val x = boom("E") } }

@JvmInline
value class V(val n: Int) { companion object { val x = boom("V") } }

fun attempt(what: String, f: () -> Any?) {
    try {
        println("$what ${f()}")
    } catch (e: ExceptionInInitializerError) {
        println("$what ExceptionInInitializerError")
    } catch (e: NoClassDefFoundError) {
        println("$what ${e.message}")
    }
}

fun number(e: E?) = when (e) {
    E.A -> 1
    null -> 2
    else -> 3
}

fun main() {
    attempt("null") { number(null) }
    attempt("entry") { E.A }
    attempt("entry again") { E.B }
    attempt("valueOf") { E.valueOf("A") }
    attempt("entries") { E.entries.size }
    attempt("name") { E.A.name }
    attempt("value") { V(1).n }
    attempt("value again") { V(1).n }
    attempt("null still") { number(null) }
}
