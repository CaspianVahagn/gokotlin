class AppEx(m: String) : Exception(m)

class CodedEx(val code: Int, m: String?) : RuntimeException(m)

open class BaseEx(m: String) : IllegalStateException(m) {
    open fun describe(): String = "base " + message
}

class DerivedEx(m: String, val extra: Int) : BaseEx(m) {
    override fun describe(): String = "derived " + extra + " " + super.describe()
}

fun kind(e: Throwable): String =
    if (e is IllegalStateException) "ISE" else if (e is RuntimeException) "RTE" else if (e is Exception) "EX" else "T"

fun main() {
    val e = IllegalStateException("x", RuntimeException("y"))
    println(e.message)
    println(e.cause?.message)
    println(e)
    println(IllegalArgumentException())
    println(IllegalArgumentException().message)
    println(RuntimeException(e))
    println(Throwable("plain").message)

    val a = AppEx("boom")
    println(a)
    println(a.message)
    val t: Throwable = a
    println(t is Exception)
    println(t is Throwable)
    println(t is RuntimeException)
    println(t is AppEx)
    println(t !is RuntimeException)
    println(kind(a))
    println(kind(e))
    println(kind(CodedEx(7, null)))
    println(kind(Error("e")))

    val c = CodedEx(42, "coded")
    println(c.code)
    println(c)

    val d = DerivedEx("deep", 3)
    println(d.describe())
    val dt: Throwable = d
    println(dt is BaseEx)
    println(dt is IllegalStateException)
    println(dt is IllegalArgumentException)
    println(d)
    val maybe: Throwable? = null
    println(maybe?.message)
    println(a.stackTraceToString().startsWith("AppEx: boom"))
    val any: Any = a
    println(any is Exception)
    println(any is Error)
    println((any as Exception).message)
}
