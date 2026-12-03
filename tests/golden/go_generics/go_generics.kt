import go.cmp.*
import go.sync.*
import go.sync.atomic.*

fun main() {
    // P-19 (Q159): a generic Go function is called with the Go type arguments of the Kotlin ones: `sync.OnceValue[int](f)`, `cmp.Or[string](...)`
    val once = onceValue { 40 + 2 }!!
    println(once())
    println(once())
    println(or("", "", "x", "y"))
    println(or(0, 0))

    // a generic Go type: the zero value `atomic.Pointer[string]` and its members, `*T` is `String?`
    val p = Pointer<String>()
    println(p.load())
    p.store("a")
    println(p.load())
    println(p.swap("b"))
    println(p.load())
}
