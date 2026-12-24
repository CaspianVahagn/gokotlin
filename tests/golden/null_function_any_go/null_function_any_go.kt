// P-462: a null function value given to a Go `any`, `...any`, a Go channel; a named Go func type keeps its name
import go.fmt.sprintf
import go.context.CancelFunc
import go.context.*
fun nh(): CancelFunc? = null
fun sh(): CancelFunc? = { }
fun <T> gen(t: T): String = sprintf("%T", t)
fun main() {
    val h = nh()
    val s = sh()
    println(sprintf("%T %T", h, s))
    val a: Any? = h
    println(a == null)
    println(sprintf("%T", a))
    val b: Any? = s
    println(b == null)
    println(sprintf("%T", b))
    val nn: CancelFunc = { }
    println(sprintf("%T", nn))
    val d: Any = nn
    println(sprintf("%T", d))
    println(gen(h))
    println(listOf<Any?>(h)[0] == null)
    println("$h")
    val m = mapOf<String, Any?>("a" to h, "b" to s)
    println(m["a"] == null)
    val c2 = withValue(background(), "k", h)
    println(c2.value("k") == null)
    val (cx, cancel) = withCancel(background())
    val q: Any? = cancel
    println(q == null)
    println(sprintf("%T", cancel))
    println(sprintf("%T", q))
}
