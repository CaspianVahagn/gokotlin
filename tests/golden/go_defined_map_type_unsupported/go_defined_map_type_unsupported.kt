import go.testing.fstest.MapFS

// P-316: the iterator() of a defined Go map type exists only for the `for` loop (Go's range); called by hand it is reported
fun main() {
    val fsys = MapFS()
    val it = fsys.iterator()
    println(it.hasNext())
}
