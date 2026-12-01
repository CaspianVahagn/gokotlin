// ptr(x) is &x: a pointer reads and writes the variable it was made from (S5-05)
fun setTo(p: Ptr<Int>, v: Int) {
    p.set(v)
}

fun main() {
    var x = 1
    val p = ptr(x)
    println(deref(p))
    setTo(p, 7)
    println(x)
    x = 9
    println(deref(p))
    val s = "a"
    var t = "b"
    val q = ptr(t)
    t = "c"
    println(deref(q) + s)
}
