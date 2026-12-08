fun main() {
    // a range is never an object: the collection functions work on a range written at the call
    val r = 1..5
    println(r.map { it * 2 })
}
