var counter = 0

fun x(): Int {
    println("x")
    return 1
}

fun y(): Int {
    println("y")
    return 2
}

fun z(): Int {
    println("z")
    return 3
}

fun next(): Int {
    counter++
    return counter
}

fun diff(a: Int, b: Int) = a - b

// the default calls y(); it runs after the passed arguments, as in Kotlin
fun mid(a: Int, b: Int = y(), c: Int) = a * 100 + b * 10 + c

// a default that reads an earlier parameter: that argument is evaluated once
fun dep(a: Int, b: Int = a + 1, c: Int = b * 2) = a * 100 + b * 10 + c

// a default that reads a global: it sees the effect of the argument before it
fun reads(a: Int, b: Int = counter) = a * 10 + b

fun main() {
    println(diff(b = x(), a = y()))
    println(mid(1, c = z()))
    println(dep(x()))
    println(dep(x(), 5))
    println(reads(next()))
}
