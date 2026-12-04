// P-77: a literal receiver with a constant end bound out of range compiles to Go and panics at run time
fun main() {
    println("hello".substring(1, 3))
    println("hello".substring(2))
    println("hello".substring(1, 9))
}
