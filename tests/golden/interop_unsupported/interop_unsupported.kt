// defer and go take a lambda literal: the body is written in place (S5-05)
fun notLambda() {
    val f = { println("f") }
    defer(f)
}

// ptr takes the address of a variable
fun notVariable(): Int {
    val p = ptr(1 + 2)
    return deref(p)
}

// defer is a statement, not a value
fun asValue() {
    println(defer { println("value") })
}

fun main() {
    notLambda()
    println(notVariable())
    asValue()
}

// a map element and a computed property have no Go address
class Box(val items: Map<String, Int>) {
    val doubled: Int get() = items.size * 2
}

fun notAddressable(b: Box): Int {
    val p = ptr(b.items["a"])
    val q = ptr(b.doubled)
    return deref(p)!! + deref(q)
}
