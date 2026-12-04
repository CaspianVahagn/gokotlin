// P-77: a literal receiver with a constant start past the end compiles to Go and panics at run time
fun main() {
    println("hello".substring(4))
    println("hello".substring(7))
}
