// P-779: a range cast to a type that would make it a value is reported with what can be written instead
fun total(x: Iterable<Int>): Int = x.sum()

fun main() {
    println((1..3) as Any)
    val c = (1..3) as ClosedRange<Int>
    println(c.start)
    println((1..3) as? String)
}
