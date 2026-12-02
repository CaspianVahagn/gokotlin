class Box(val label: String?)

fun maybe(flag: Boolean): Int? = if (flag) 1 else null

fun main() {
    println(maybe(true)!! + 1)
    val b = Box("ok")
    println(b.label!!)
    println("before")
    val n = maybe(false)!!
    println("unreachable " + n)
}
