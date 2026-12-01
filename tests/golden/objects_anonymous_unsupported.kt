open class Base

fun reassigned(): Int {
    var n = 1
    val o = object {
        fun get() = n
    }
    n = 2
    return o.get()
}

fun extended(): Int {
    val o = object : Base() {
        fun get() = 1
    }
    return o.get()
}

fun main() {
    println(reassigned())
    println(extended())
}
