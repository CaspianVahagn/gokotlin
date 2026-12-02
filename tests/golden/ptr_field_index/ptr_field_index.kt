// ptr(p.field) is &p.field and ptr(xs[i]) is &xs[i]: the pointer reads and writes the field / the element (Q152)
class Counter(var count: Int, var label: String)

fun bump(p: Ptr<Int>) {
    p.set(deref(p) + 1)
}

fun main() {
    val c = Counter(1, "a")
    val pc = ptr(c.count)
    bump(pc)
    bump(pc)
    println(c.count)
    c.count = 10
    println(deref(pc))

    val xs = mutableListOf(1, 2, 3)
    val px = ptr(xs[1])
    px.set(20)
    println(xs[0].toString() + xs[1] + xs[2])

    val arr = arrayOf("x", "y")
    val pa = ptr(arr[0])
    pa.set("z")
    println(arr[0] + arr[1])

    val pl = ptr(c.label)
    pl.set(deref(pl) + "!")
    println(c.label)
}
