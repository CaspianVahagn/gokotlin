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

// a deferred block in a try would run when the try closure exits
fun inTry() {
    try {
        defer { println("in try") }
    } catch (e: Exception) {
        println("caught")
    }
}

// defer is a statement, not a value
fun asValue() {
    println(defer { println("value") })
}

fun main() {
    notLambda()
    println(notVariable())
    inTry()
    asValue()
}
