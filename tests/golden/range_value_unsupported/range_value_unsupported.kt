// P-440: a range is no Go value; only a range written at the call or kept in a local val has first / last / step / isEmpty() / count()
class Box(val r: IntRange)

fun span(r: IntRange): Int = r.last - r.first

fun make(n: Int): IntRange = 0 until n

fun show(x: Any) = println(x)

fun main(args: Array<String>) {
    var v = 1..3
    println(v.first)
    println(Box(1..2).r.isEmpty())
    println(make(3).step)
    // a val that is also used as a value is not rewritten at all; reported where it is used
    val used = 0 until 4
    println(used.last)
    show(used)
    println(used.first)
    // unsigned ranges stay out
    println((1u..3u).first)
    // a non-constant step
    val k = args.size + 1
    val stepped = 0..10 step k
    println(stepped.last)
}
