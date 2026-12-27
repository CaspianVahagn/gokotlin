// P-727: an `object` that extends a stdlib exception is one value with the message, cause, stack trace and toString of an exception (the names have no package, unlike the JVM).
object Err : Exception("obj")
data object Dat : RuntimeException("dat")
object Bare : Exception()
object Caused : Exception("c", IllegalStateException("inner"))
object Over : Exception("base") {
    override val message: String get() = "over"
}
object Str : IllegalArgumentException("s") {
    override fun toString(): String = "Str!"
}
object Wrap : Exception(RuntimeException("w"))
object Named : Exception("n") {
    val kind = 7
    fun kind(x: Int) = x + 1
    fun unwrap() = "u"
}
sealed class Fail(m: String) : Exception(m) {
    object Missing : Fail("missing")
    data object Closed : Fail("closed")
    class Other(val n: Int) : Fail("other $n")
}
var inits = 0
object Lazy1 : Exception("lazy") {
    var count = 0
    init { inits++ }
}
fun thr(e: Throwable): Nothing = throw e
fun name(f: Fail) = when (f) {
    Fail.Missing -> "M"
    Fail.Closed -> "C"
    is Fail.Other -> "O${f.n}"
}
fun main() {
    println(Err)
    println(Dat)
    println(Bare)
    println(Caused)
    println(Over)
    println(Str)
    println(Wrap)
    println(Err.message)
    println(Err.cause)
    println(Caused.cause)
    println(Over.message)
    println(Wrap.message)
    repeat(2) {
        try { throw Err } catch (e: Exception) { println(e == Err); println(e.message) }
    }
    try { thr(Dat) } catch (e: RuntimeException) { println(e == Dat) }
    try { throw Str } catch (e: IllegalArgumentException) { println("caught $e") }
    for (f in listOf(Fail.Missing, Fail.Closed, Fail.Other(3))) {
        try { throw f } catch (e: Fail) { println("${name(e)} ${e.message} $e") }
    }
    println(Fail.Missing.toString())
    println(Fail.Closed)
    println(inits)
    Lazy1.count++
    println(inits)
    println(Lazy1.count)
    println(Err.stackTraceToString().lineSequence().first())
    println(Caused.stackTraceToString().contains("inner"))
    val all: List<Fail> = listOf(Fail.Missing, Fail.Missing, Fail.Closed)
    println(all.toSet().size)
    println(all[0] === Fail.Missing)
    println(Err === Err)
    println(Named.kind + Named.kind(1))
    println(Named.unwrap())
    println(Named)
    println(Err.toString())
    println(Err.hashCode() == Err.hashCode())
    println("$Err and $Dat")
    val r = runCatching { throw Err }
    println(r.exceptionOrNull() == Err)
}
