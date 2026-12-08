import go.example.com.fluent.*
import go.regexp.mustCompile

fun main() {
    // no `!!` on a constructor or a builder step
    val b = newBuilder().add("a").sep("-").add("b")
    println(b.string())
    // P-127: the signature decides, not the name: `Must...` results are non-null too, `Compile` (with an error) throws
    println(mustBuilder("x", "y").string())
    println(mustCompile("a+b").matchString("caab"))
    // a method with a doc that says "nil" and a method without parameters stay nullable
    val tail = newBuilder().add("tail")
    b.chain(tail)
    println(b.follow(0)!!.string())
    println(b.parent()?.string())
    println(find("x") == null)
    println(newMaybe(false) == null)
    // P-112: a chain of value-receiver methods keeps the Go value; the receiver of each link is a copy
    val base = newStyle()
    val loud = base.bold(true).width(8)
    println(loud.render())
    println(base.render())
    println(newStyle().width(3).bold(true).render())
}
