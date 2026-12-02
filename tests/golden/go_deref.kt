import go.image.*
import go.strings.*

fun main() {
    // a Go struct that is passed and returned by value is a class in Kotlin: the call copies it
    val p = pt(1, 2)
    val q = p.add(pt(10, 20))
    println("${p.x},${p.y} ${q.x},${q.y}")
    println(p.string())

    // a field is read and written in place; copy() is a Go struct copy
    val c = p.copy()
    c.x = 5
    println("${p.x} ${c.x}")

    // a struct field that is a struct is the place itself
    val r = rect(0, 0, 4, 3)
    r.min.x = 1
    println("${r.min.x} ${r.dx()} ${r.dy()}")
    println(r.size().string())
    println(p.eq(c))

    // a pointer receiver: the zero value of a struct is `T()`
    val b = Builder()
    b.writeString("a")
    b.writeString("b")
    println(b.string() + b.len())
}
