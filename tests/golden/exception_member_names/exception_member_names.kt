class AppError(val kind: String, val stack: Int) : Exception("app failed") {
    fun cause(): String = "$kind/$stack"
    fun error(): Int = stack * 2
    val unwrap: Boolean = stack > 1
    fun string(): String = "AppError(" + kind + ")"
}

open class Base(val message2: String) : RuntimeException(message2) {
    open fun kind(): String = "base"
}

class Derived : Base("derived") {
    override fun kind(): String = "derived"
}

fun main() {
    val e = AppError("io", 3)
    println(e.kind)
    println(e.stack)
    println(e.cause())
    println(e.error())
    println(e.unwrap)
    println(e.string())
    println(e.message)
    try {
        throw e
    } catch (x: AppError) {
        println("caught " + x.kind + " " + x.message)
    }
    val d: Base = Derived()
    println(d.kind())
    println(d.message)
}
