import go.example.com.fluent.*

fun main() {
    // no `!!` on a constructor or a builder step
    val b = newBuilder().add("a").sep("-").add("b")
    println(b.string())
    // a method with a doc that says "nil" and a method without parameters stay nullable
    val tail = newBuilder().add("tail")
    b.chain(tail)
    println(b.follow(0)!!.string())
    println(b.parent()?.string())
    println(find("x") == null)
    println(newMaybe(false) == null)
}
