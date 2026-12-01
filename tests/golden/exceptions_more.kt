class MsgEx : Exception() {
    override val message: String? get() = "custom"
}

fun make(flag: Boolean): Exception? = if (flag) IllegalStateException("on") else null

fun main() {
    val m = MsgEx()
    println(m.message)
    println(m)
    m.printStackTrace()
    println(m.cause)
    val x: Exception? = make(true)
    println(x)
    println(make(false))
    val y = Exception(IllegalStateException("inner"))
    println(y.message)
    println(y.cause)
    println("t: " + y)
}
